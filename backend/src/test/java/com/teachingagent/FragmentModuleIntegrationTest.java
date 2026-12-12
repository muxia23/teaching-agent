package com.teachingagent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.fragment.entity.FragmentEntity;
import com.teachingagent.fragment.repository.FragmentRepository;
import com.teachingagent.material.entity.MaterialEntity;
import com.teachingagent.material.repository.MaterialRepository;
import com.teachingagent.parse.entity.ParseJobEntity;
import com.teachingagent.parse.repository.ParseJobRepository;
import com.teachingagent.parse.service.ParseJobAsyncRunner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class FragmentModuleIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private ParseJobRepository parseJobRepository;
    @Autowired
    private MaterialRepository materialRepository;
    @Autowired
    private ParseJobAsyncRunner parseJobAsyncRunner;
    @Autowired
    private FragmentRepository fragmentRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void ensureSecondUserExists() {
        Integer count = jdbcTemplate.queryForObject(
                "select count(*) from users where id = ?",
                Integer.class,
                "usr_2002"
        );
        if (count != null && count == 0) {
            jdbcTemplate.update(
                    """
                    insert into users (id, username, password_hash, name, email, role, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, current_timestamp, current_timestamp)
                    """,
                    "usr_2002", "teacher02", "123456", "李老师", "teacher02@example.com", "TEACHER"
            );
        }
    }

    @Test
    void shouldGenerateFragmentsAfterParseAndSupportListDetailAndFilter() throws Exception {
        String token = login();
        String projectId = createProject(token);
        String materialId = createMaterial(token, projectId, "lesson.pdf", "application/pdf", "pdf-content");
        String parseJobId = createParseJob(token, projectId, materialId, false);

        waitParseJobDone(token, parseJobId, Duration.ofSeconds(6));

        MvcResult listResult = mockMvc.perform(get("/projects/{projectId}/fragments", projectId)
                        .header("Authorization", "Bearer " + token)
                        .queryParam("materialId", materialId)
                        .queryParam("sourceType", "PDF")
                        .queryParam("fragmentType", "PARAGRAPH"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].materialId").value(materialId))
                .andExpect(jsonPath("$.data.items[0].parseJobId").value(parseJobId))
                .andExpect(jsonPath("$.data.items[0].sourceType").value("PDF"))
                .andExpect(jsonPath("$.data.items[0].anchorJson").isString())
                .andReturn();

        String fragmentId = objectMapper.readTree(listResult.getResponse().getContentAsString())
                .path("data").path("items").get(0).path("id").asText();

        mockMvc.perform(get("/fragments/{fragmentId}", fragmentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(fragmentId))
                .andExpect(jsonPath("$.data.contentText").isString())
                .andExpect(jsonPath("$.data.sequenceNo").isNumber())
                .andExpect(jsonPath("$.data.anchorJson").isString());

        mockMvc.perform(get("/projects/{projectId}/fragments", "proj_not_exists")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));

        mockMvc.perform(get("/fragments/{fragmentId}", "frag_not_exists")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40406));
    }

    @Test
    void shouldBeIdempotentWhenAsyncSuccessIsTriggeredAgainForSameParseJob() throws Exception {
        String token = login();
        String projectId = createProject(token);
        String materialId = createMaterial(token, projectId, "again.pdf", "application/pdf", "again-content");
        String parseJobId = createParseJob(token, projectId, materialId, false);

        waitParseJobDone(token, parseJobId, Duration.ofSeconds(6));
        long firstCount = fragmentRepository.countByParseJobId(parseJobId);
        assertThat(firstCount).isGreaterThan(0);

        ParseJobEntity parseJob = parseJobRepository.findById(parseJobId).orElseThrow();
        MaterialEntity material = materialRepository.findById(materialId).orElseThrow();
        parseJobAsyncRunner.runJob(parseJobId, List.of(material), false);

        waitParseJobDone(token, parseJobId, Duration.ofSeconds(6));
        long secondCount = fragmentRepository.countByParseJobId(parseJobId);
        assertThat(secondCount).isEqualTo(firstCount);
    }

    @Test
    void shouldReplaceOldFragmentsWhenCreatingNewParseJobForSameMaterial() throws Exception {
        String token = login();
        String projectId = createProject(token);
        String materialId = createMaterial(token, projectId, "rerun.pdf", "application/pdf", "rerun-content");

        String firstParseJobId = createParseJob(token, projectId, materialId, false);
        waitParseJobDone(token, firstParseJobId, Duration.ofSeconds(6));
        long firstDbCount = fragmentRepository.countByMaterialId(materialId);
        assertThat(firstDbCount).isGreaterThan(0);

        String secondParseJobId = createParseJob(token, projectId, materialId, false);
        waitParseJobDone(token, secondParseJobId, Duration.ofSeconds(6));

        long secondDbCount = fragmentRepository.countByMaterialId(materialId);
        assertThat(secondDbCount).isEqualTo(firstDbCount);

        List<FragmentEntity> currentFragments = fragmentRepository.listByMaterialIds(List.of(materialId));
        assertThat(currentFragments)
                .isNotEmpty()
                .allMatch(fragment -> secondParseJobId.equals(fragment.getParseJobId()));
    }

    @Test
    void shouldSupportKeywordPaginationSortingAndProjectOwnershipChecks() throws Exception {
        String ownerToken = login();
        String otherToken = login("teacher02", "123456");
        String projectId = createProject(ownerToken);
        String materialId = createMaterial(ownerToken, projectId, "filter.pdf", "application/pdf", "filter-content");
        String parseJobId = createParseJob(ownerToken, projectId, materialId, false);

        waitParseJobDone(ownerToken, parseJobId, Duration.ofSeconds(6));

        MvcResult baseList = mockMvc.perform(get("/projects/{projectId}/fragments", projectId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .queryParam("materialId", materialId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].materialId").value(materialId))
                .andReturn();

        JsonNode items = objectMapper.readTree(baseList.getResponse().getContentAsString()).path("data").path("items");
        assertThat(items.size()).isGreaterThan(1);
        String snippet = items.get(0).path("snippet").asText();
        String keyword = snippet.substring(0, Math.min(2, snippet.length()));

        mockMvc.perform(get("/projects/{projectId}/fragments", projectId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .queryParam("keyword", keyword)
                        .queryParam("materialId", materialId)
                        .queryParam("fragmentType", "PARAGRAPH")
                        .queryParam("anchorType", "PAGE_PARAGRAPH"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].snippet").isString())
                .andExpect(jsonPath("$.data.items[0].updatedAt").isString())
                .andExpect(jsonPath("$.data.items[0].anchor.anchorType").value("PAGE_PARAGRAPH"));

        MvcResult ascResult = mockMvc.perform(get("/projects/{projectId}/fragments", projectId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .queryParam("materialId", materialId)
                        .queryParam("page", "1")
                        .queryParam("pageSize", "1")
                        .queryParam("sortDirection", "ASC"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pageInfo.page").value(1))
                .andExpect(jsonPath("$.data.pageInfo.pageSize").value(1))
                .andReturn();

        MvcResult descResult = mockMvc.perform(get("/projects/{projectId}/fragments", projectId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .queryParam("materialId", materialId)
                        .queryParam("page", "1")
                        .queryParam("pageSize", "1")
                        .queryParam("sortDirection", "DESC"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pageInfo.page").value(1))
                .andExpect(jsonPath("$.data.pageInfo.pageSize").value(1))
                .andReturn();

        String ascFirstId = objectMapper.readTree(ascResult.getResponse().getContentAsString())
                .path("data").path("items").get(0).path("id").asText();
        String descFirstId = objectMapper.readTree(descResult.getResponse().getContentAsString())
                .path("data").path("items").get(0).path("id").asText();
        assertThat(ascFirstId).isNotEqualTo(descFirstId);

        mockMvc.perform(get("/projects/{projectId}/fragments", projectId)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
    }

    private String login() throws Exception {
        return login("teacher01", "123456");
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("accessToken").asText();
    }

    private String createProject(String token) throws Exception {
        MvcResult result = mockMvc.perform(post("/projects")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"碎片项目-" + System.nanoTime() + "\",\"subject\":\"语文\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("id").asText();
    }

    private String createMaterial(String token, String projectId, String fileName, String mimeType, String content) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", fileName, mimeType, content.getBytes());
        MvcResult result = mockMvc.perform(multipart("/projects/{projectId}/materials", projectId)
                        .file(file)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("id").asText();
    }

    private String createParseJob(String token, String projectId, String materialId, boolean mockFail) throws Exception {
        String body = "{\"materialIds\":[\"" + materialId + "\"],\"options\":{\"mockFail\":" + mockFail + "}}";
        MvcResult result = mockMvc.perform(post("/projects/{projectId}/parse-jobs", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isAccepted())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("id").asText();
    }

    private JsonNode waitParseJobDone(String token, String parseJobId, Duration timeout) throws Exception {
        long deadline = System.currentTimeMillis() + timeout.toMillis();
        while (System.currentTimeMillis() < deadline) {
            MvcResult result = mockMvc.perform(get("/parse-jobs/{parseJobId}", parseJobId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode data = objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
            String statusValue = data.path("status").asText();
            if ("SUCCEEDED".equals(statusValue) || "FAILED".equals(statusValue) || "CANCELED".equals(statusValue)) {
                return data;
            }
            Thread.sleep(120);
        }
        throw new AssertionError("parse job not completed in time");
    }
}
