package com.teachingagent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.fragment.repository.FragmentRepository;
import com.teachingagent.infra.adapter.SearchAdapter;
import org.apache.poi.sl.usermodel.Placeholder;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFNotes;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.apache.poi.xslf.usermodel.XSLFTextBox;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.awt.Rectangle;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * PPTX Fragment 端到端集成测试
 *
 * 覆盖场景：
 * A. notes 解析验证
 * B. 同页多表格解析验证
 * C. 幂等性回归
 */
@SpringBootTest(properties = {
        "app.providers.object-storage=stub",
        "app.providers.search=elasticsearch",
        "app.providers.parse-engine=poi",
        "app.elasticsearch.endpoint=http://127.0.0.1:9200"
})
@AutoConfigureMockMvc
class PptxFragmentIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private FragmentRepository fragmentRepository;
    @Autowired
    private SearchAdapter searchAdapter;

    // ==================== 场景 A: notes 解析验证 ====================

    @Test
    void shouldParsePptxNotesAndPersistToDb() throws Exception {
        String token = login();
        String projectId = createProject(token);

        byte[] pptxWithNotes = createPptxWithNotesSample();
        String materialId = createMaterial(token, projectId, "notes-test.pptx", pptxWithNotes);

        String parseJobId = createParseJob(token, projectId, materialId);
        waitParseJobDone(token, parseJobId, Duration.ofSeconds(15));

        // 验证 parse-job 成功
        JsonNode jobData = getParseJobData(token, parseJobId);
        assertThat(jobData.path("status").asText()).isEqualTo("SUCCEEDED");
        assertThat(jobData.path("resultSummaryText").asText()).contains("poi-succeeded");

        int totalFragments = jobData.path("resultSummary").path("totalFragments").asInt();
        assertThat(totalFragments).isGreaterThan(0);

        // 验证 DB 中有 notes fragment（通过 fragmentRepository 直接查询）
        List<com.teachingagent.fragment.entity.FragmentEntity> dbFragments =
                fragmentRepository.listByMaterialIds(List.of(materialId));

        assertThat(dbFragments)
                .as("DB should contain fragments from parse job")
                .hasSize(totalFragments);

        boolean hasNotesFragment = dbFragments.stream()
                .anyMatch(f -> "SLIDE_NOTE".equals(f.getFragmentType()));
        assertThat(hasNotesFragment)
                .as("Should have SLIDE_NOTE fragment for notes content")
                .isTrue();

        String notesContent = dbFragments.stream()
                .filter(f -> "SLIDE_NOTE".equals(f.getFragmentType()))
                .findFirst()
                .map(com.teachingagent.fragment.entity.FragmentEntity::getContentText)
                .orElse("");

        assertThat(notesContent)
                .as("Notes fragment contentText should contain expected notes text")
                .contains("讲解重点");
    }

    // ==================== 场景 B: 同页多表格解析验证 ====================

    @Test
    void shouldParseTwoTablesOnSameSlideAsSeparateTableFragments() throws Exception {
        String token = login();
        String projectId = createProject(token);

        byte[] pptxWithTwoTables = createPptxWithTwoTablesSample();
        String materialId = createMaterial(token, projectId, "two-tables.pptx", pptxWithTwoTables);

        String parseJobId = createParseJob(token, projectId, materialId);
        waitParseJobDone(token, parseJobId, Duration.ofSeconds(15));

        JsonNode jobData = getParseJobData(token, parseJobId);
        assertThat(jobData.path("status").asText()).isEqualTo("SUCCEEDED");

        List<com.teachingagent.fragment.entity.FragmentEntity> dbFragments =
                fragmentRepository.listByMaterialIds(List.of(materialId));

        assertThat(dbFragments.size())
                .as("Should have 3 fragments: HEADING + TABLE + TABLE")
                .isEqualTo(3);

        List<com.teachingagent.fragment.entity.FragmentEntity> tableFragments =
                dbFragments.stream()
                        .filter(f -> "TABLE".equals(f.getFragmentType()))
                        .toList();

        assertThat(tableFragments)
                .as("Should have exactly 2 TABLE fragments")
                .hasSize(2);

        // 验证第一个表格内容
        boolean hasTable1Content = tableFragments.stream()
                .anyMatch(f -> f.getContentText().contains("表格一标题")
                        && f.getContentText().contains("项目A")
                        && f.getContentText().contains("100"));
        assertThat(hasTable1Content)
                .as("First table should contain expected content")
                .isTrue();

        // 验证第二个表格内容
        boolean hasTable2Content = tableFragments.stream()
                .anyMatch(f -> f.getContentText().contains("表格二标题")
                        && f.getContentText().contains("项目B")
                        && f.getContentText().contains("200"));
        assertThat(hasTable2Content)
                .as("Second table should contain expected content")
                .isTrue();

        // 验证 anchorJson 中 blockIndex 不会覆盖
        for (com.teachingagent.fragment.entity.FragmentEntity table : tableFragments) {
            JsonNode anchor = objectMapper.readTree(table.getAnchorJson());
            assertThat(anchor.has("blockIndex"))
                    .as("Table fragment anchorJson should contain blockIndex")
                    .isTrue();
        }
    }

    // ==================== 场景 C: 幂等性回归 ====================

    @Test
    void shouldBeIdempotentWhenRerunningParseJobForSamePptxMaterial() throws Exception {
        String token = login();
        String projectId = createProject(token);

        byte[] pptxContent = createPptxWithNotesSample();
        String materialId = createMaterial(token, projectId, "idempotent-test.pptx", pptxContent);

        String firstParseJobId = createParseJob(token, projectId, materialId);
        waitParseJobDone(token, firstParseJobId, Duration.ofSeconds(15));

        long firstDbCount = fragmentRepository.countByMaterialId(materialId);
        assertThat(firstDbCount)
                .as("First parse should generate fragments")
                .isGreaterThan(0);

        String secondParseJobId = createParseJob(token, projectId, materialId);
        waitParseJobDone(token, secondParseJobId, Duration.ofSeconds(15));

        long secondDbCount = fragmentRepository.countByMaterialId(materialId);
        assertThat(secondDbCount)
                .as("Second parse should not increase fragment count (idempotent)")
                .isEqualTo(firstDbCount);

        List<com.teachingagent.fragment.entity.FragmentEntity> currentFragments =
                fragmentRepository.listByMaterialIds(List.of(materialId));

        assertThat(currentFragments)
                .as("All fragments should be from latest parse job after rerun")
                .allMatch(f -> secondParseJobId.equals(f.getParseJobId()));
    }

    // ==================== 辅助方法 ====================

    private String login() throws Exception {
        MvcResult result = mockMvc.perform(post("/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"teacher01\",\"password\":\"123456\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();
    }

    private String createProject(String token) throws Exception {
        MvcResult result = mockMvc.perform(post("/projects")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"PPTX测试项目-" + System.nanoTime() + "\",\"subject\":\"测试\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("id").asText();
    }

    private String createMaterial(String token, String projectId, String fileName, byte[] content) throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                fileName,
                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                content
        );
        MvcResult result = mockMvc.perform(multipart("/projects/{projectId}/materials", projectId)
                        .file(file)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("id").asText();
    }

    private String createParseJob(String token, String projectId, String materialId) throws Exception {
        MvcResult result = mockMvc.perform(post("/projects/{projectId}/parse-jobs", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"materialIds\":[\"" + materialId + "\"]}"))
                .andExpect(status().isAccepted())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("id").asText();
    }

    private JsonNode getParseJobData(String token, String parseJobId) throws Exception {
        MvcResult result = mockMvc.perform(get("/parse-jobs/{parseJobId}", parseJobId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
    }

    private void waitParseJobDone(String token, String parseJobId, Duration timeout) throws Exception {
        long deadline = System.currentTimeMillis() + timeout.toMillis();
        while (System.currentTimeMillis() < deadline) {
            JsonNode data = getParseJobData(token, parseJobId);
            String statusValue = data.path("status").asText();
            if ("SUCCEEDED".equals(statusValue) || "FAILED".equals(statusValue) || "CANCELED".equals(statusValue)) {
                Thread.sleep(1000); // 确保 DB 事务完成
                return;
            }
            Thread.sleep(200);
        }
        throw new AssertionError("parse job not completed in time: " + parseJobId);
    }

    // ==================== PPTX 样例生成方法 ====================

    private byte[] createPptxWithNotesSample() throws IOException {
        try (XMLSlideShow slideShow = new XMLSlideShow();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            XSLFSlide slide = slideShow.createSlide();

            XSLFTextBox title = slide.createTextBox();
            title.setAnchor(new Rectangle(36, 24, 640, 48));
            title.setPlaceholder(Placeholder.TITLE);
            title.setText("课程总览");

            XSLFTextBox content = slide.createTextBox();
            content.setAnchor(new Rectangle(36, 96, 640, 120));
            content.setText("本页正文块用于说明教学目标。");

            slideShow.createNotesMaster();
            XSLFNotes notes = slideShow.getNotesSlide(slide);
            XSLFTextBox notesBox = notes.createTextBox();
            notesBox.setAnchor(new Rectangle(36, 36, 500, 80));
            notesBox.setText("讲解重点：先讲背景，再讲定义。");

            slideShow.write(outputStream);
            return outputStream.toByteArray();
        }
    }

    private byte[] createPptxWithTwoTablesSample() throws IOException {
        try (XMLSlideShow slideShow = new XMLSlideShow();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            XSLFSlide slide = slideShow.createSlide();

            XSLFTextBox title = slide.createTextBox();
            title.setAnchor(new Rectangle(36, 24, 640, 48));
            title.setPlaceholder(Placeholder.TITLE);
            title.setText("双表格测试页");

            XSLFTable table1 = slide.createTable(2, 2);
            table1.setAnchor(new Rectangle(36, 80, 300, 100));
            table1.getCell(0, 0).setText("表格一标题");
            table1.getCell(0, 1).setText("数值");
            table1.getCell(1, 0).setText("项目A");
            table1.getCell(1, 1).setText("100");

            XSLFTable table2 = slide.createTable(2, 2);
            table2.setAnchor(new Rectangle(36, 200, 300, 100));
            table2.getCell(0, 0).setText("表格二标题");
            table2.getCell(0, 1).setText("数值");
            table2.getCell(1, 0).setText("项目B");
            table2.getCell(1, 1).setText("200");

            slideShow.write(outputStream);
            return outputStream.toByteArray();
        }
    }
}
