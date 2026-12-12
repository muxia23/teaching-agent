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
class EndToEndMainChainIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void shouldCompleteMainChainFromLoginToArtifactAccessLink() throws Exception {
        String token = login();
        String projectId = createProject(token, "主链路收口项目");
        String materialId = createMaterial(token, projectId, "chain.pdf", "application/pdf", "chain-content");

        String parseJobId = createParseJob(token, projectId, materialId, false);
        JsonNode parseDone = waitParseJobDone(token, parseJobId, Duration.ofSeconds(8));
        assertThat(parseDone.path("status").asText()).isEqualTo("SUCCEEDED");

        String generationJobId = createGenerationJob(token, projectId, "COURSEWARE");
        uploadDeckSource(token, generationJobId);
        JsonNode generationDone = waitGenerationJobDone(token, generationJobId, Duration.ofSeconds(8));
        assertThat(generationDone.path("status").asText()).isEqualTo("SUCCEEDED");

        MvcResult artifactsList = mockMvc.perform(get("/projects/{projectId}/artifacts", projectId)
                        .header("Authorization", "Bearer " + token)
                        .queryParam("generationJobId", generationJobId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].generationJobId").value(generationJobId))
                .andReturn();

        JsonNode artifactItems = objectMapper.readTree(artifactsList.getResponse().getContentAsString())
                .path("data").path("items");
        String artifactId = findArtifactByType(artifactItems, "COURSEWARE_SVG_PAGES").path("id").asText();

        MvcResult accessLink = mockMvc.perform(get("/artifacts/{artifactId}/access-link", artifactId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.url").isString())
                .andExpect(jsonPath("$.data.provider").isString())
                .andExpect(jsonPath("$.data.method").value("GET"))
                .andExpect(jsonPath("$.data.accessType").value("PRESIGNED_URL"))
                .andExpect(jsonPath("$.data.expireAt").isNotEmpty())
                .andReturn();

        String accessUrl = read(accessLink, "data", "url");
        byte[] downloaded = mockMvc.perform(get(accessUrl))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        assertThat(new String(downloaded)).contains("\"pages\"");
    }

    @Test
    void shouldRejectGenerationWhenSourceTypeDoesNotMatchOutputType() throws Exception {
        String token = login();
        String projectId = createProject(token, "失败场景项目");
        String generationJobId = createGenerationJob(token, projectId, "COURSEWARE");

        MockMultipartFile file = new MockMultipartFile("file", "game.html", "text/html", "<p>x</p>".getBytes());
        mockMvc.perform(multipart("/generation-jobs/{generationJobId}/sources", generationJobId)
                        .file(file)
                        .param("sourceType", "GAME_HTML")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
    }

    @Test
    void shouldRejectUploadForUnknownGenerationJob() throws Exception {
        String token = login();
        MockMultipartFile file = new MockMultipartFile("file", "courseware-deck.json", "application/json", "{\"slides\":[]}".getBytes());
        mockMvc.perform(multipart("/generation-jobs/{generationJobId}/sources", "gj_not_exists")
                        .file(file)
                        .param("sourceType", "COURSEWARE_DECK_JSON")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40408));
    }

    private String login() throws Exception {
        MvcResult result = mockMvc.perform(post("/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"teacher01\",\"password\":\"123456\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result, "data", "accessToken");
    }

    private String createProject(String token, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/projects")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"subject\":\"语文\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result, "data", "id");
    }

    private String createMaterial(String token, String projectId, String fileName, String mimeType, String content) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", fileName, mimeType, content.getBytes());
        MvcResult result = mockMvc.perform(multipart("/projects/{projectId}/materials", projectId)
                        .file(file)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result, "data", "id");
    }

    private String createParseJob(String token, String projectId, String materialId, boolean mockFail) throws Exception {
        String body = "{\"materialIds\":[\"" + materialId + "\"],\"options\":{\"mockFail\":" + mockFail + "}}";
        MvcResult result = mockMvc.perform(post("/projects/{projectId}/parse-jobs", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isAccepted())
                .andReturn();
        return read(result, "data", "id");
    }

    private String createGenerationJob(String token, String projectId, String outputType) throws Exception {
        MvcResult result = mockMvc.perform(post("/projects/{projectId}/generation-jobs", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title":"阶段收口生成",
                                  "outputType":"%s",
                                  "contentProfile":{"lessonTitle":"主链路课时","subject":"语文"},
                                  "sourceSelection":{"mode":"UPLOAD"}
                                }
                                """.formatted(outputType)))
                .andExpect(status().isAccepted())
                .andReturn();
        return read(result, "data", "id");
    }

    private void uploadDeckSource(String token, String generationJobId) throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "courseware-deck.json",
                "application/json",
                """
                        {"deckTitle":"Main chain","slides":[
                          {"index":1,"layout":"cover","title":"Main chain"},
                          {"index":2,"layout":"content","title":"Goal","slots":{"body":"Log in, generate and download."}}]}
                        """.getBytes()
        );
        mockMvc.perform(multipart("/generation-jobs/{generationJobId}/sources", generationJobId)
                        .file(file)
                        .param("sourceType", "COURSEWARE_DECK_JSON")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.sourceType").value("COURSEWARE_DECK_JSON"));
    }

    private JsonNode waitParseJobDone(String token, String parseJobId, Duration timeout) throws Exception {
        long deadline = System.currentTimeMillis() + timeout.toMillis();
        while (System.currentTimeMillis() < deadline) {
            MvcResult result = mockMvc.perform(get("/parse-jobs/{id}", parseJobId)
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
        throw new AssertionError("parse job timeout");
    }

    private JsonNode waitGenerationJobDone(String token, String generationJobId, Duration timeout) throws Exception {
        long deadline = System.currentTimeMillis() + timeout.toMillis();
        while (System.currentTimeMillis() < deadline) {
            MvcResult result = mockMvc.perform(get("/generation-jobs/{id}", generationJobId)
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
        throw new AssertionError("generation job timeout");
    }

    private String read(MvcResult result, String... path) throws Exception {
        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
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
