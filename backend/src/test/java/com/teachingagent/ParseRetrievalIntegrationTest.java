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
class ParseRetrievalIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void shouldSupportFragmentsAndTranscriptionSessionApis() throws Exception {
        String token = login();
        String projectId = createProject(token);
        String materialId = createMaterial(token, projectId);
        String parseJobId = createParseJob(token, projectId, materialId);
        waitParseJobDone(token, parseJobId, Duration.ofSeconds(5));

        MvcResult listFragments = mockMvc.perform(get("/projects/{projectId}/fragments", projectId)
                        .header("Authorization", "Bearer " + token)
                        .queryParam("anchorType", "PAGE_PARAGRAPH"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].anchor.anchorType").value("PAGE_PARAGRAPH"))
                .andReturn();
        String fragmentId = objectMapper.readTree(listFragments.getResponse().getContentAsString())
                .path("data").path("items").get(0).path("id").asText();

        mockMvc.perform(get("/fragments/{fragmentId}", fragmentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.anchor.pageNumber").value(1));
    }

    @Test
    void shouldReturnNotFoundForUnknownFragment() throws Exception {
        String token = login();
        mockMvc.perform(get("/fragments/{fragmentId}", "frag_not_exists")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40406));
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
        String name = "解析项目-" + System.nanoTime();
        MvcResult result = mockMvc.perform(post("/projects")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"subject\":\"语文\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("id").asText();
    }

    private String createMaterial(String token, String projectId) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "lesson.pdf", "application/pdf", "demo-content".getBytes());
        MvcResult result = mockMvc.perform(multipart("/projects/{projectId}/materials", projectId)
                        .file(file)
                        .param("title", "教材")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andReturn();
        String id = objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("id").asText();
        assertThat(id).startsWith("mat_");
        return id;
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

    private void waitParseJobDone(String token, String parseJobId, Duration timeout) throws Exception {
        long deadline = System.currentTimeMillis() + timeout.toMillis();
        while (System.currentTimeMillis() < deadline) {
            MvcResult result = mockMvc.perform(get("/parse-jobs/{parseJobId}", parseJobId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn();
            String statusValue = objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("status").asText();
            if ("SUCCEEDED".equals(statusValue) || "FAILED".equals(statusValue) || "CANCELED".equals(statusValue)) {
                return;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("parse job not completed within timeout");
    }
}
