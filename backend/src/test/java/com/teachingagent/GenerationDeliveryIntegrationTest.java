package com.teachingagent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class GenerationDeliveryIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void shouldSupportGenerationArtifactFlows() throws Exception {
        String token = login();
        String projectId = createProject(token);
        String generationJobId = createGenerationJob(token, projectId);
        uploadCoursewareSource(token, generationJobId);
        waitGenerationDone(token, generationJobId, Duration.ofSeconds(8));

        mockMvc.perform(get("/projects/{projectId}/generation-jobs", projectId)
                        .header("Authorization", "Bearer " + token)
                        .queryParam("status", "SUCCEEDED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(generationJobId));

        mockMvc.perform(get("/generation-jobs/{id}", generationJobId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.artifactCount").value(1))
                .andExpect(jsonPath("$.data.status").value("SUCCEEDED"));

        mockMvc.perform(patch("/generation-jobs/{id}", generationJobId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"desiredStatus\":\"CANCELED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40901));

        MvcResult artifacts = mockMvc.perform(get("/projects/{projectId}/artifacts", projectId)
                        .header("Authorization", "Bearer " + token)
                        .queryParam("generationJobId", generationJobId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].artifactType").value("COURSEWARE_SVG_PAGES"))
                .andReturn();
        String artifactId = objectMapper.readTree(artifacts.getResponse().getContentAsString())
                .path("data").path("items").get(0).path("id").asText();
        assertThat(artifactId).startsWith("art_");

        mockMvc.perform(get("/artifacts/{artifactId}", artifactId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(artifactId))
                .andExpect(jsonPath("$.data.storageKey").isString());

        mockMvc.perform(get("/artifacts/{artifactId}/access-link", artifactId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.method").value("GET"));

        mockMvc.perform(get("/artifacts/{artifactId}/content", artifactId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(result ->
                        assertThat(result.getResponse().getHeader("Content-Disposition"))
                                .contains("inline"))
                .andExpect(result ->
                        assertThat(result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                                .contains("古诗导学"));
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

    private String createGenerationJob(String token, String projectId) throws Exception {
        MvcResult result = mockMvc.perform(post("/projects/{projectId}/generation-jobs", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title":"古诗课件",
                                  "outputType":"COURSEWARE",
                                  "contentProfile":{"lessonTitle":"古诗","subject":"语文"},
                                  "sourceSelection":{"mode":"UPLOAD"}
                                }
                                """))
                .andExpect(status().isAccepted())
                .andReturn();
        return read(result, "data", "id");
    }

    private void uploadCoursewareSource(String token, String generationJobId) throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "courseware-deck.json",
                "application/json",
                """
                        {"deckTitle":"古诗导学","slides":[
                          {"index":1,"layout":"cover","title":"古诗导学"},
                          {"index":2,"layout":"content","title":"课堂流程","slots":{"body":{"blocks":[{"type":"bullets","items":["朗读","赏析"]}]}}}]}
                        """.getBytes()
        );
        mockMvc.perform(multipart("/generation-jobs/{generationJobId}/sources", generationJobId)
                        .file(file)
                        .param("sourceType", "COURSEWARE_DECK_JSON")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.sourceType").value("COURSEWARE_DECK_JSON"));
    }

    private void waitGenerationDone(String token, String generationJobId, Duration timeout) throws Exception {
        long deadline = System.currentTimeMillis() + timeout.toMillis();
        while (System.currentTimeMillis() < deadline) {
            MvcResult poll = mockMvc.perform(get("/generation-jobs/{id}", generationJobId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn();
            String statusValue = read(poll, "data", "status");
            if ("SUCCEEDED".equals(statusValue) || "FAILED".equals(statusValue) || "CANCELED".equals(statusValue)) {
                return;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("generation job timeout");
    }

    private String read(MvcResult result, String... path) throws Exception {
        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
        for (String p : path) {
            node = node.path(p);
        }
        return node.asText();
    }
}
