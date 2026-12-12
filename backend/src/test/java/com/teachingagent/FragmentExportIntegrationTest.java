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

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class FragmentExportIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void shouldExportTxtAndAllowSignedDownload() throws Exception {
        String token = login();
        String projectId = createProject(token);
        String materialId = createMaterial(token, projectId, "export-source.pdf", "application/pdf", "export-content");
        String parseJobId = createParseJob(token, projectId, materialId);

        waitParseJobDone(token, parseJobId, Duration.ofSeconds(6));

        MvcResult exportResult = mockMvc.perform(post("/projects/{projectId}/fragments/export", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "format": "txt",
                                  "fileName": "lesson fragments"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fileName").value("lesson_fragments.txt"))
                .andExpect(jsonPath("$.data.mimeType").value("text/plain"))
                .andExpect(jsonPath("$.data.fileSize").isNumber())
                .andExpect(jsonPath("$.data.storageKey").value(org.hamcrest.Matchers.containsString("/exports/")))
                .andExpect(jsonPath("$.data.accessLink").isString())
                .andReturn();

        JsonNode exportData = objectMapper.readTree(exportResult.getResponse().getContentAsString()).path("data");
        URI downloadUri = URI.create(exportData.path("accessLink").asText());

        MvcResult downloadResult = mockMvc.perform(get(downloadUri))
                .andExpect(status().isOk())
                .andReturn();

        String txtBody = new String(downloadResult.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(downloadResult.getResponse().getContentType()).startsWith("text/plain");
        assertThat(txtBody).contains("===== 来源资料 =====");
        assertThat(txtBody).contains("资料名称: export-source.pdf");
        assertThat(txtBody).contains("===== 内容片段 =====");
        assertThat(txtBody).contains("[片段 ");
    }

    @Test
    void shouldExportJsonWithFragmentSubsetAndWithoutMetadata() throws Exception {
        String token = login();
        String projectId = createProject(token);
        String materialId = createMaterial(token, projectId, "subset.pdf", "application/pdf", "subset-content");
        String parseJobId = createParseJob(token, projectId, materialId);

        waitParseJobDone(token, parseJobId, Duration.ofSeconds(6));
        List<String> fragmentIds = listFragmentIds(token, projectId, materialId);
        assertThat(fragmentIds).hasSizeGreaterThanOrEqualTo(2);

        String requestBody = """
                {
                  "format": "json",
                  "fragmentIds": ["%s", "%s"],
                  "includeMetadata": false,
                  "fileName": "subset-export"
                }
                """.formatted(fragmentIds.get(0), fragmentIds.get(1));

        MvcResult exportResult = mockMvc.perform(post("/projects/{projectId}/fragments/export", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fileName").value("subset-export.json"))
                .andExpect(jsonPath("$.data.mimeType").value("application/json"))
                .andReturn();

        URI downloadUri = URI.create(objectMapper.readTree(exportResult.getResponse().getContentAsString())
                .path("data").path("accessLink").asText());

        MvcResult downloadResult = mockMvc.perform(get(downloadUri))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode exportJson = objectMapper.readTree(downloadResult.getResponse().getContentAsByteArray());
        assertThat(exportJson.path("projectId").asText()).isEqualTo(projectId);
        assertThat(exportJson.path("totalFragments").asInt()).isEqualTo(2);
        assertThat(exportJson.path("fragments")).hasSize(2);
        assertThat(exportJson.has("materials")).isFalse();
        assertThat(exportJson.path("fragments").get(0).has("anchor")).isFalse();
    }

    @Test
    void shouldReturnNoFragmentsFoundWhenProjectHasNoFragments() throws Exception {
        String token = login();
        String projectId = createProject(token);

        mockMvc.perform(post("/projects/{projectId}/fragments/export", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"format\":\"txt\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40413));
    }

    @Test
    void shouldRejectUnsupportedFormat() throws Exception {
        String token = login();
        String projectId = createProject(token);

        mockMvc.perform(post("/projects/{projectId}/fragments/export", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"format\":\"xml\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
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
                        .content("{\"name\":\"导出项目-" + System.nanoTime() + "\",\"subject\":\"语文\"}"))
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

    private String createParseJob(String token, String projectId, String materialId) throws Exception {
        MvcResult result = mockMvc.perform(post("/projects/{projectId}/parse-jobs", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"materialIds\":[\"" + materialId + "\"],\"parseMode\":\"AUTO\"}"))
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

    private List<String> listFragmentIds(String token, String projectId, String materialId) throws Exception {
        MvcResult listResult = mockMvc.perform(get("/projects/{projectId}/fragments", projectId)
                        .header("Authorization", "Bearer " + token)
                        .queryParam("materialId", materialId)
                        .queryParam("pageSize", "20"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode items = objectMapper.readTree(listResult.getResponse().getContentAsString()).path("data").path("items");
        List<String> ids = new ArrayList<>();
        for (JsonNode item : items) {
            ids.add(item.path("id").asText());
        }
        return ids;
    }
}
