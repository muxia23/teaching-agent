package com.teachingagent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.fragment.entity.FragmentEntity;
import com.teachingagent.fragment.repository.FragmentRepository;
import com.teachingagent.infra.adapter.OcrAdapter;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.providers.object-storage=stub",
        "app.providers.search=stub",
        "app.providers.parse-engine=router",
        "app.providers.pdf-extractor=pdfbox"
})
@AutoConfigureMockMvc
class ScannedPdfParseIntegrationTest {

    static {
        System.setProperty("java.awt.headless", "true");
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private FragmentRepository fragmentRepository;

    @MockBean
    private OcrAdapter ocrAdapter;

    @Test
    void shouldParseScannedPdfThroughRouterPersistPageNumbersAndRemainIdempotent() throws Exception {
        when(ocrAdapter.recognize(any(), eq("scan-page-1.png"))).thenReturn(new OcrAdapter.OcrResult(
                "PAGE ONE",
                List.of(
                        block(1, "PAGE ONE"),
                        block(2, "SECOND BLOCK")
                )
        ));
        when(ocrAdapter.recognize(any(), eq("scan-page-2.png"))).thenReturn(new OcrAdapter.OcrResult(
                "PAGE TWO",
                List.of(block(1, "PAGE TWO"))
        ));

        String token = login();
        String projectId = createProject(token);
        String materialId = createMaterial(token, projectId, "scan.pdf", "application/pdf", createScannedPdfBytes(2));

        String firstParseJobId = createParseJob(token, projectId, materialId);
        JsonNode firstParseJob = waitParseJobDone(token, firstParseJobId, Duration.ofSeconds(8));

        assertThat(firstParseJob.path("status").asText()).isEqualTo("SUCCEEDED");
        assertThat(firstParseJob.path("resultSummaryText").asText()).contains("scannedPdf=1");
        assertThat(firstParseJob.path("resultSummaryText").asText()).contains("tika=0");
        assertThat(firstParseJob.path("resultSummaryText").asText()).contains("ocr=0");

        List<FragmentEntity> firstFragments = fragmentRepository.listByMaterialIds(List.of(materialId)).stream()
                .sorted(Comparator.comparing(FragmentEntity::getSequenceNo))
                .toList();
        assertThat(firstFragments).hasSize(3);
        assertThat(firstFragments).extracting(FragmentEntity::getParseJobId).containsOnly(firstParseJobId);
        assertThat(firstFragments).extracting(FragmentEntity::getSourceType).containsOnly("PDF");
        assertThat(firstFragments).extracting(FragmentEntity::getFragmentType).containsOnly("OCR_TEXT");
        assertThat(firstFragments).extracting(FragmentEntity::getPageNumber).containsExactly(1, 1, 2);
        assertThat(firstFragments).extracting(FragmentEntity::getBlockIndex).containsExactly(1, 2, 1);
        assertThat(firstFragments).extracting(FragmentEntity::getSequenceNo).containsExactly(1, 2, 3);
        assertThat(firstFragments.get(0).getAnchorJson()).contains("\"pageIndex\":1");
        assertThat(firstFragments.get(2).getAnchorJson()).contains("\"pageIndex\":2");

        String secondParseJobId = createParseJob(token, projectId, materialId);
        JsonNode secondParseJob = waitParseJobDone(token, secondParseJobId, Duration.ofSeconds(8));

        assertThat(secondParseJob.path("status").asText()).isEqualTo("SUCCEEDED");

        List<FragmentEntity> secondFragments = fragmentRepository.listByMaterialIds(List.of(materialId)).stream()
                .sorted(Comparator.comparing(FragmentEntity::getSequenceNo))
                .toList();
        assertThat(secondFragments).hasSize(3);
        assertThat(secondFragments).extracting(FragmentEntity::getParseJobId).containsOnly(secondParseJobId);
        assertThat(secondFragments).extracting(FragmentEntity::getPageNumber).containsExactly(1, 1, 2);
        assertThat(secondFragments).extracting(FragmentEntity::getSequenceNo).containsExactly(1, 2, 3);
    }

    private String login() throws Exception {
        MvcResult result = mockMvc.perform(post("/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"teacher01\",\"password\":\"123456\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("accessToken").asText();
    }

    private String createProject(String token) throws Exception {
        MvcResult result = mockMvc.perform(post("/projects")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"扫描 PDF 项目-" + System.nanoTime() + "\",\"subject\":\"语文\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("id").asText();
    }

    private String createMaterial(String token, String projectId, String fileName, String mimeType, byte[] content) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", fileName, mimeType, content);
        MvcResult result = mockMvc.perform(multipart("/projects/{projectId}/materials", projectId)
                        .file(file)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("id").asText();
    }

    private String createParseJob(String token, String projectId, String materialId) throws Exception {
        MvcResult result = mockMvc.perform(post("/projects/{projectId}/parse-jobs", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"materialIds\":[\"" + materialId + "\"]}"))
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

    private byte[] createScannedPdfBytes(int pageCount) throws Exception {
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            for (int pageIndex = 0; pageIndex < pageCount; pageIndex++) {
                PDPage page = new PDPage(PDRectangle.A4);
                document.addPage(page);

                BufferedImage image = new BufferedImage(640, 320, BufferedImage.TYPE_INT_RGB);
                Graphics2D graphics = image.createGraphics();
                graphics.setColor(Color.WHITE);
                graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
                graphics.setColor(Color.BLACK);
                graphics.fillRect(80, 100, 260, 24);
                graphics.fillRect(80, 150, 320, 24);
                graphics.dispose();

                PDImageXObject pdImage = LosslessFactory.createFromImage(document, image);
                try (PDPageContentStream contentStream = new PDPageContentStream(document, page)) {
                    contentStream.drawImage(pdImage, 40, 320, 520, 260);
                }
            }
            document.save(outputStream);
            return outputStream.toByteArray();
        }
    }

    private OcrAdapter.OcrBlock block(int blockIndex, String text) {
        int x = 10 + (blockIndex * 2);
        int y = 20 + (blockIndex * 40);
        int width = 120;
        int height = 24;
        return new OcrAdapter.OcrBlock(
                blockIndex,
                text,
                new OcrAdapter.BoundingBox(x, y, width, height),
                List.of(
                        new OcrAdapter.Point(x, y),
                        new OcrAdapter.Point(x + width, y),
                        new OcrAdapter.Point(x + width, y + height),
                        new OcrAdapter.Point(x, y + height)
                ),
                0.98
        );
    }
}
