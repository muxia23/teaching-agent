package com.teachingagent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.generation.default-source-response-delay-ms=200",
        "app.generation.default-fallback-delay-ms.default-min=200",
        "app.generation.default-fallback-delay-ms.default-max=400",
        "app.generation.default-fallback-delay-ms.courseware-min=300",
        "app.generation.default-fallback-delay-ms.courseware-max=500"
})
@AutoConfigureMockMvc
class GenerationArtifactStage2IntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldCreateCoursewareArtifactFromDeckJsonSource() throws Exception {
        String token = login();
        String projectId = createProject(token);
        String generationJobId = createGenerationJob(token, projectId, "COURSEWARE", "阶段二课件");

        uploadSource(token, generationJobId, "COURSEWARE_DECK_JSON", "courseware-deck.json",
                """
                        {"deckTitle":"古诗导学","slides":[
                          {"index":1,"layout":"cover","title":"古诗导学"},
                          {"index":2,"layout":"content","title":"课堂流程","slots":{"body":"朗读、赏析"}}]}
                        """,
                true);

        JsonNode done = waitGenerationDone(token, generationJobId, Duration.ofSeconds(8));
        assertThat(done.path("status").asText()).isEqualTo("SUCCEEDED");
        assertThat(done.path("artifactCount").asInt()).isEqualTo(1);

        MvcResult artifacts = mockMvc.perform(get("/generation-jobs/{generationJobId}/artifacts", generationJobId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode artifactItems = objectMapper.readTree(artifacts.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("items");
        JsonNode pages = findArtifactByType(artifactItems, "COURSEWARE_SVG_PAGES");
        assertThat(pages.path("previewSupported").asBoolean()).isTrue();
        assertThat(pages.path("fileName").asText()).endsWith(".pages.json");
    }

    @Test
    void shouldFallbackToDefaultSourcesWhenFileIsMissing() throws Exception {
        String token = login();
        String projectId = createProject(token);

        String coursewareJobId = createGenerationJob(token, projectId, "COURSEWARE", "默认课件");
        String coursewareSourceId = sourceIdOf(uploadSourceWithoutFile(token, coursewareJobId, null)
                .andExpect(jsonPath("$.data.sourceType").value("COURSEWARE_DECK_JSON"))
                .andExpect(jsonPath("$.data.fileName").value("courseware-deck.json"))
                .andReturn());
        assertThat(waitGenerationDone(token, coursewareJobId, Duration.ofSeconds(8)).path("status").asText()).isEqualTo("SUCCEEDED");
        MvcResult coursewareArtifacts = mockMvc.perform(get("/generation-jobs/{generationJobId}/artifacts", coursewareJobId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode coursewareArtifactItems = objectMapper.readTree(coursewareArtifacts.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("items");
        assertThat(findArtifactByType(coursewareArtifactItems, "COURSEWARE_PPTX").path("fileName").asText())
                .isEqualTo("古诗_slides.pptx");
        assertThat(findArtifactByType(coursewareArtifactItems, "COURSEWARE_SVG_PAGES").path("previewSupported").asBoolean())
                .isTrue();
        assertSourceAccessLinkWorks(token, coursewareSourceId, MediaType.APPLICATION_JSON, "Red-Black Trees");
    }

    @Test
    void shouldRejectInvalidGenerationRequestsAndSourceTypeMismatch() throws Exception {
        String token = login();
        String projectId = createProject(token);

        mockMvc.perform(post("/projects/{projectId}/generation-jobs", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"缺 outputType\",\"contentProfile\":{\"lessonTitle\":\"古诗\"}}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));

        mockMvc.perform(post("/projects/{projectId}/generation-jobs", "proj_not_exists")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"不存在项目\",\"outputType\":\"COURSEWARE\",\"contentProfile\":{\"lessonTitle\":\"古诗\"}}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));

        mockMvc.perform(post("/projects/{projectId}/generation-jobs", "proj_not_exists")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title":"不存在项目",
                                  "outputType":"COURSEWARE",
                                  "contentProfile":{"lessonTitle":"古诗"},
                                  "sourceSelection":{"mode":"UPLOAD"}
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));

        String generationJobId = createGenerationJob(token, projectId, "COURSEWARE", "校验课件");
        MockMultipartFile htmlFile = new MockMultipartFile("file", "game.html", "text/html", "<p>wrong</p>".getBytes());
        mockMvc.perform(multipart("/generation-jobs/{generationJobId}/sources", generationJobId)
                        .file(htmlFile)
                        .param("sourceType", "GAME_HTML")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));

        mockMvc.perform(patch("/generation-jobs/{id}", generationJobId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"desiredStatus\":\"CANCELED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELED"));

        MockMultipartFile canceledFile = new MockMultipartFile("file", "courseware-deck.json", "application/json", "{\"slides\":[]}".getBytes());
        mockMvc.perform(multipart("/generation-jobs/{generationJobId}/sources", generationJobId)
                        .file(canceledFile)
                        .param("sourceType", "COURSEWARE_DECK_JSON")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40901));
    }

    @Test
    void shouldMarkGenerationFailedAndLeaveNoArtifactsWhenSourceCannotRender() throws Exception {
        String token = login();
        String projectId = createProject(token);
        String generationJobId = createGenerationJob(token, projectId, "COURSEWARE", "失败课件");

        uploadSource(token, generationJobId, "COURSEWARE_DECK_JSON", "courseware-deck.json", "{\"slides\":\"broken\"}", true);
        JsonNode done = waitGenerationDone(token, generationJobId, Duration.ofSeconds(8));
        assertThat(done.path("status").asText()).isEqualTo("FAILED");
        assertThat(done.path("errorMessage").asText()).isNotBlank();

        mockMvc.perform(get("/generation-jobs/{generationJobId}/artifacts", generationJobId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0));

        mockMvc.perform(get("/generation-jobs/{generationJobId}/sources", generationJobId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].status").value("FAILED"));
    }

    private String login() throws Exception {
        MvcResult result = mockMvc.perform(post("/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"teacher01\",\"password\":\"123456\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result, "data", "accessToken");
    }

    private String createProject(String token) throws Exception {
        MvcResult result = mockMvc.perform(post("/projects")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"生成项目-" + System.nanoTime() + "\",\"subject\":\"语文\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result, "data", "id");
    }

    private String createGenerationJob(String token, String projectId, String outputType, String title) throws Exception {
        MvcResult result = mockMvc.perform(post("/projects/{projectId}/generation-jobs", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "%s",
                                  "outputType": "%s",
                                  "contentProfile": {"lessonTitle": "古诗", "subject": "语文"},
                                  "sourceSelection": {"mode": "UPLOAD"},
                                  "renderOptions": {"theme": "stage2"}
                                }
                                """.formatted(title, outputType)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn();
        return read(result, "data", "id");
    }

    private String uploadSource(String token,
                                String generationJobId,
                                String sourceType,
                                String fileName,
                                String content,
                                boolean autoStartRender) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", fileName, detectMimeType(fileName), content.getBytes());
        MvcResult result = mockMvc.perform(multipart("/generation-jobs/{generationJobId}/sources", generationJobId)
                        .file(file)
                        .param("sourceType", sourceType)
                        .param("autoStartRender", Boolean.toString(autoStartRender))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.sourceType").value(sourceType))
                .andReturn();
        return read(result, "data", "id");
    }

    private String detectMimeType(String fileName) {
        if (fileName.endsWith(".html")) {
            return "text/html";
        }
        if (fileName.endsWith(".xhtml")) {
            return "application/xhtml+xml";
        }
        if (fileName.endsWith(".json")) {
            return "application/json";
        }
        return MediaType.APPLICATION_OCTET_STREAM_VALUE;
    }

    private org.springframework.test.web.servlet.ResultActions uploadSourceWithoutFile(String token,
                                                                                       String generationJobId,
                                                                                       String sourceType) throws Exception {
        var request = multipart("/generation-jobs/{generationJobId}/sources", generationJobId)
                .param("autoStartRender", "true")
                .header("Authorization", "Bearer " + token);
        if (sourceType != null) {
            request.param("sourceType", sourceType);
        }
        return mockMvc.perform(request)
                .andExpect(status().isCreated());
    }

    private JsonNode waitGenerationDone(String token, String generationJobId, Duration timeout) throws Exception {
        long deadline = System.currentTimeMillis() + timeout.toMillis();
        while (System.currentTimeMillis() < deadline) {
            MvcResult poll = mockMvc.perform(get("/generation-jobs/{id}", generationJobId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode data = objectMapper.readTree(poll.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
            String statusValue = data.path("status").asText();
            if ("SUCCEEDED".equals(statusValue) || "FAILED".equals(statusValue) || "CANCELED".equals(statusValue)) {
                return data;
            }
            Thread.sleep(120);
        }
        throw new AssertionError("generation timeout");
    }

    private String sourceIdOf(MvcResult uploadResult) throws Exception {
        return objectMapper.readTree(uploadResult.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data")
                .path("id")
                .asText();
    }

    private void assertSourceAccessLinkWorks(String token,
                                             String sourceId,
                                             MediaType expectedContentType,
                                             String expectedSnippet) throws Exception {
        MvcResult accessLink = mockMvc.perform(get("/generation-sources/{generationSourceId}/access-link", sourceId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.provider").value("mock"))
                .andReturn();

        String accessUrl = objectMapper.readTree(accessLink.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data")
                .path("url")
                .asText();

        MvcResult downloaded = mockMvc.perform(get(accessUrl))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().contentTypeCompatibleWith(expectedContentType))
                .andReturn();

        String body = new String(downloaded.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(body).contains(expectedSnippet);
    }

    private void assertArtifactAccessLinkWorks(String token,
                                               String artifactId,
                                               MediaType expectedContentType,
                                               String expectedSnippet) throws Exception {
        MvcResult accessLink = mockMvc.perform(get("/artifacts/{artifactId}/access-link", artifactId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.provider").value("mock"))
                .andReturn();

        String accessUrl = objectMapper.readTree(accessLink.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data")
                .path("url")
                .asText();

        MvcResult downloaded = mockMvc.perform(get(accessUrl))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().contentTypeCompatibleWith(expectedContentType))
                .andReturn();

        String body = new String(downloaded.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(body).contains(expectedSnippet);
    }

    private String read(MvcResult result, String... path) throws Exception {
        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        for (String p : path) {
            node = node.path(p);
        }
        return node.asText();
    }

    private JsonNode findArtifactByType(JsonNode items, String artifactType) {
        for (JsonNode item : items) {
            if (artifactType.equals(item.path("artifactType").asText())) {
                return item;
            }
        }
        throw new AssertionError("artifact type not found: " + artifactType);
    }
}
