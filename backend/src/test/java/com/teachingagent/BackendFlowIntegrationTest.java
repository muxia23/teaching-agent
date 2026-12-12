package com.teachingagent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class BackendFlowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldCoverHealthSessionProjectMaterialAndParseJobFlows() throws Exception {
        Integer userCount = jdbcTemplate.queryForObject("select count(*) from users", Integer.class);
        assertThat(userCount).isNotNull().isGreaterThan(0);

        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.dependencies.database").value("UP"))
                .andExpect(jsonPath("$.data.dependencies.objectStorage").value("UP"))
                .andExpect(jsonPath("$.data.dependencies.searchEngine").value("UP"));

        SessionTokens tokens = loginAndGetTokens();
        String token = tokens.accessToken();

        mockMvc.perform(get("/users/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("teacher01"));

        MvcResult refreshed = mockMvc.perform(post("/session-tokens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + tokens.refreshToken() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").exists())
                .andReturn();
        String refreshedToken = objectMapper.readTree(refreshed.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();
        token = refreshedToken;

        String projectId = createProjectAndGetId(token);
        String materialId = createMaterialAndGetId(token, projectId);
        Integer uploadRecordCount = jdbcTemplate.queryForObject(
                "select count(*) from material_upload_records where material_id = ?",
                Integer.class,
                materialId
        );
        assertThat(uploadRecordCount).isNotNull().isEqualTo(1);
        String parseJobId = createParseJobAndGetId(token, projectId, materialId);

        mockMvc.perform(get("/projects/{projectId}", projectId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(projectId));

        mockMvc.perform(get("/materials/{materialId}/access-link", materialId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.method").value("GET"));

        mockMvc.perform(patch("/parse-jobs/{parseJobId}", parseJobId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"desiredStatus\":\"CANCELED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELED"));

        mockMvc.perform(delete("/sessions/current")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/users/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").exists());
    }

    private SessionTokens loginAndGetTokens() throws Exception {
        MvcResult result = mockMvc.perform(post("/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"teacher01@example.com\",\"password\":\"123456\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.accessToken").exists())
                .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return new SessionTokens(root.path("data").path("accessToken").asText(), root.path("data").path("refreshToken").asText());
    }

    private record SessionTokens(String accessToken, String refreshToken) {
    }

    private String createProjectAndGetId(String token) throws Exception {
        MvcResult result = mockMvc.perform(post("/projects")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"七年级古诗导学\",\"subject\":\"语文\",\"gradeLevel\":\"七年级\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        String id = root.path("data").path("id").asText();
        assertThat(id).startsWith("proj_");
        return id;
    }

    private String createMaterialAndGetId(String token, String projectId) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "lesson.pdf", "application/pdf", "demo-content".getBytes());
        MvcResult result = mockMvc.perform(multipart("/projects/{projectId}/materials", projectId)
                        .file(file)
                        .param("title", "教材")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.fileType").value("PDF"))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("id").asText();
    }

    private String createParseJobAndGetId(String token, String projectId, String materialId) throws Exception {
        MvcResult result = mockMvc.perform(post("/projects/{projectId}/parse-jobs", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"materialIds\":[\"" + materialId + "\"],\"parseMode\":\"AUTO\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("id").asText();
    }
}
