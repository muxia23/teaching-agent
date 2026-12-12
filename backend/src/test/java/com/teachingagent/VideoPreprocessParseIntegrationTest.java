package com.teachingagent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.fragment.repository.FragmentRepository;
import com.teachingagent.infra.adapter.FfmpegAdapter;
import com.teachingagent.infra.adapter.ObjectStorageAdapter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.providers.object-storage=stub",
        "app.providers.search=stub",
        "app.providers.parse-engine=router"
})
@AutoConfigureMockMvc
class VideoPreprocessParseIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private ObjectStorageAdapter objectStorageAdapter;
    @Autowired
    private FragmentRepository fragmentRepository;

    @MockBean
    private FfmpegAdapter ffmpegAdapter;

    @Test
    void shouldPreprocessVideoThroughRouterAndPersistIntermediateOutputsWithoutFragments() throws Exception {
        when(ffmpegAdapter.preprocess(any())).thenReturn(new FfmpegAdapter.VideoPreprocessResult(
                12,
                new FfmpegAdapter.ExtractedAudio("lesson.wav", "audio/wav", "audio-bytes".getBytes(StandardCharsets.UTF_8)),
                List.of(
                        new FfmpegAdapter.ExtractedFrame(1, "frame-001.png", "image/png", "frame-1".getBytes(StandardCharsets.UTF_8)),
                        new FfmpegAdapter.ExtractedFrame(2, "frame-002.png", "image/png", "frame-2".getBytes(StandardCharsets.UTF_8))
                )
        ));

        String token = login();
        String projectId = createProject(token);
        String materialId = createMaterial(token, projectId, "lesson.mp4", "video/mp4", "fake-video-content".getBytes(StandardCharsets.UTF_8));

        String parseJobId = createParseJob(token, projectId, materialId);
        JsonNode parseDone = waitParseJobDone(token, parseJobId, Duration.ofSeconds(8));

        assertThat(parseDone.path("status").asText()).isEqualTo("SUCCEEDED");
        assertThat(parseDone.path("resultSummaryText").asText()).contains("video=1");
        assertThat(parseDone.path("resultSummary").path("totalFragments").asInt()).isEqualTo(0);
        assertThat(fragmentRepository.listByMaterialIds(List.of(materialId))).isEmpty();

        JsonNode videoSummary = extractVideoSummary(parseDone.path("resultSummaryText").asText());
        JsonNode materialSummary = videoSummary.path("materials").get(0);
        assertThat(materialSummary.path("materialId").asText()).isEqualTo(materialId);
        assertThat(materialSummary.path("durationSeconds").asInt()).isEqualTo(12);
        assertThat(materialSummary.path("keyFrameCount").asInt()).isEqualTo(2);

        String audioPath = materialSummary.path("audioPath").asText();
        String framePrefix = materialSummary.path("keyFramePathPrefix").asText();
        assertThat(new String(objectStorageAdapter.readObject(audioPath), StandardCharsets.UTF_8)).isEqualTo("audio-bytes");
        assertThat(new String(objectStorageAdapter.readObject(framePrefix + "frame-001.png"), StandardCharsets.UTF_8)).isEqualTo("frame-1");
        assertThat(new String(objectStorageAdapter.readObject(framePrefix + "frame-002.png"), StandardCharsets.UTF_8)).isEqualTo("frame-2");

        MvcResult materialResult = mockMvc.perform(get("/materials/{materialId}", materialId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode materialData = objectMapper.readTree(materialResult.getResponse().getContentAsString()).path("data");
        assertThat(materialData.path("technicalMeta").path("durationSeconds").asInt()).isEqualTo(12);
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
                        .content("{\"name\":\"视频预处理项目-" + System.nanoTime() + "\",\"subject\":\"信息技术\"}"))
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

    private JsonNode extractVideoSummary(String resultSummaryText) throws Exception {
        int detailStart = resultSummaryText.indexOf(";videoDetails=");
        assertThat(detailStart).isGreaterThanOrEqualTo(0);
        String json = resultSummaryText.substring(detailStart + ";videoDetails=".length());
        return objectMapper.readTree(json);
    }
}
