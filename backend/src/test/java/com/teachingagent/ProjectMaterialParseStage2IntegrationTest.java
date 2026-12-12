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
class ProjectMaterialParseStage2IntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void shouldSupportProjectCrudAndMaterialFlow() throws Exception {
        String token = login();

        MvcResult created = mockMvc.perform(post("/projects")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"阶段二项目\",\"subject\":\"语文\",\"stage\":\"七年级\",\"description\":\"desc\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.title").value("阶段二项目"))
                .andExpect(jsonPath("$.data.stage").value("七年级"))
                .andReturn();

        String projectId = objectMapper.readTree(created.getResponse().getContentAsString()).path("data").path("id").asText();

        mockMvc.perform(get("/projects")
                        .header("Authorization", "Bearer " + token)
                        .queryParam("page", "1")
                        .queryParam("pageSize", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").exists());

        mockMvc.perform(get("/projects/{projectId}", projectId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(projectId));

        mockMvc.perform(patch("/projects/{projectId}", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"阶段二项目-更新\",\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("阶段二项目-更新"))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));

        MockMultipartFile file = new MockMultipartFile("file", "stage2.pdf", "application/pdf", "content".getBytes());
        MvcResult materialCreated = mockMvc.perform(multipart("/projects/{projectId}/materials", projectId)
                        .file(file)
                        .param("materialType", "PDF")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.uploadStatus").value("UPLOADED"))
                .andExpect(jsonPath("$.data.parseStatus").value("UPLOADED"))
                .andReturn();

        String materialId = objectMapper.readTree(materialCreated.getResponse().getContentAsString()).path("data").path("id").asText();

        mockMvc.perform(get("/projects/{projectId}", projectId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.metrics.materialCount").value(1))
                .andExpect(jsonPath("$.data.metrics.parsedMaterialCount").value(0))
                .andExpect(jsonPath("$.data.metrics.parseJobCount").value(0));

        mockMvc.perform(get("/projects/{projectId}/materials", projectId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(materialId));

        mockMvc.perform(get("/materials/{materialId}", materialId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(materialId));

        mockMvc.perform(get("/materials/{materialId}/access-link", materialId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.url").isString())
                .andExpect(jsonPath("$.data.provider").isString())
                .andExpect(jsonPath("$.data.expireAt").isNotEmpty())
                .andExpect(jsonPath("$.data.method").value("GET"));

        mockMvc.perform(delete("/materials/{materialId}", materialId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/projects/{projectId}", projectId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.metrics.materialCount").value(0))
                .andExpect(jsonPath("$.data.metrics.parsedMaterialCount").value(0));

        mockMvc.perform(get("/materials/{materialId}/access-link", materialId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40402));

        mockMvc.perform(delete("/projects/{projectId}", projectId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/projects/{projectId}", projectId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
    }

    @Test
    void shouldRunParseJobAsyncAndWriteFailureMessage() throws Exception {
        String token = login();
        String projectId = createProject(token, "异步解析项目");
        String successMaterialId = createMaterial(token, projectId, "ok.pdf", "application/pdf", "ok-content");
        String failMaterialId = createMaterial(token, projectId, "fail.pdf", "application/pdf", "fail-content");

        String successJobId = createParseJob(token, projectId, successMaterialId, false);
        JsonNode successJob = waitParseJobDone(token, successJobId, Duration.ofSeconds(6));
        assertThat(successJob.path("status").asText()).isEqualTo("SUCCEEDED");
        assertThat(successJob.path("resultSummary").path("totalMaterials").asInt()).isEqualTo(1);
        assertMaterialParseStatus(token, successMaterialId, "PARSED");
        mockMvc.perform(get("/projects/{projectId}", projectId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.metrics.materialCount").value(2))
                .andExpect(jsonPath("$.data.metrics.parsedMaterialCount").value(1))
                .andExpect(jsonPath("$.data.metrics.parseJobCount").value(1))
                .andExpect(jsonPath("$.data.metrics.fragmentCount").value(3));

        String failJobId = createParseJob(token, projectId, failMaterialId, true);
        JsonNode failJob = waitParseJobDone(token, failJobId, Duration.ofSeconds(6));
        assertThat(failJob.path("status").asText()).isEqualTo("FAILED");
        assertThat(failJob.path("errorMessage").asText()).isNotBlank();
        assertMaterialParseStatus(token, failMaterialId, "FAILED");
        mockMvc.perform(get("/projects/{projectId}", projectId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.metrics.materialCount").value(2))
                .andExpect(jsonPath("$.data.metrics.parsedMaterialCount").value(1))
                .andExpect(jsonPath("$.data.metrics.parseJobCount").value(2))
                .andExpect(jsonPath("$.data.metrics.fragmentCount").value(3));
    }

    @Test
    void shouldRejectInvalidMaterialAndParseAssociations() throws Exception {
        String token = login();
        String p1 = createProject(token, "项目A");
        String p2 = createProject(token, "项目B");

        mockMvc.perform(get("/projects/{projectId}/materials", "proj_not_exist")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));

        MockMultipartFile empty = new MockMultipartFile("file", "empty.pdf", "application/pdf", new byte[0]);
        mockMvc.perform(multipart("/projects/{projectId}/materials", p1)
                        .file(empty)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));

        MockMultipartFile file = new MockMultipartFile("file", "a.pdf", "application/pdf", "123".getBytes());
        MvcResult matResult = mockMvc.perform(multipart("/projects/{projectId}/materials", p1)
                        .file(file)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andReturn();
        String materialId = objectMapper.readTree(matResult.getResponse().getContentAsString()).path("data").path("id").asText();

        mockMvc.perform(get("/materials/{materialId}", "mat_not_exist")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40402));

        mockMvc.perform(post("/projects/{projectId}/parse-jobs", p2)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"materialIds\":[\"" + materialId + "\"]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40901));
    }

    private String login() throws Exception {
        MvcResult result = mockMvc.perform(post("/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"teacher01\",\"password\":\"123456\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("accessToken").asText();
    }

    private String createProject(String token, String title) throws Exception {
        MvcResult result = mockMvc.perform(post("/projects")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"" + title + "\",\"subject\":\"语文\",\"stage\":\"七年级\"}"))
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
                .andExpect(jsonPath("$.data.status").value("PENDING"))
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
            Thread.sleep(100);
        }
        throw new AssertionError("parse job not completed in time");
    }

    private void assertMaterialParseStatus(String token, String materialId, String expectedStatus) throws Exception {
        mockMvc.perform(get("/materials/{materialId}", materialId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.parseStatus").value(expectedStatus));
    }
}
