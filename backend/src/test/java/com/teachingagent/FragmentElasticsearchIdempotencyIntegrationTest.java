package com.teachingagent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.fragment.repository.FragmentRepository;
import com.teachingagent.infra.adapter.SearchAdapter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.providers.search=elasticsearch",
        "app.elasticsearch.endpoint=http://127.0.0.1:19200"
})
@AutoConfigureMockMvc
class FragmentElasticsearchIdempotencyIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private FragmentRepository fragmentRepository;
    @Autowired
    private SearchAdapter searchAdapter;

    @Test
    void shouldKeepSearchIndexStableWhenRerunningParseJobForSameMaterial() throws Exception {
        String token = login();
        String projectId = createProject(token);
        String materialId = createMaterial(token, projectId, "es-rerun.pdf", "application/pdf", "es-rerun-content");

        String firstParseJobId = createParseJob(token, projectId, materialId);
        waitParseJobDone(token, firstParseJobId, Duration.ofSeconds(6));
        long firstDbCount = fragmentRepository.countByMaterialId(materialId);
        assertThat(searchAdapter.searchFragments(projectId, null, materialId, null, null)).hasSize((int) firstDbCount);

        String secondParseJobId = createParseJob(token, projectId, materialId);
        waitParseJobDone(token, secondParseJobId, Duration.ofSeconds(6));

        long secondDbCount = fragmentRepository.countByMaterialId(materialId);
        List<SearchAdapter.FragmentDocument> indexed = searchAdapter.searchFragments(projectId, null, materialId, null, null);
        assertThat(secondDbCount).isEqualTo(firstDbCount);
        assertThat(indexed).hasSize((int) secondDbCount);

        String thirdParseJobId = createParseJob(token, projectId, materialId);
        waitParseJobDone(token, thirdParseJobId, Duration.ofSeconds(6));

        long thirdDbCount = fragmentRepository.countByMaterialId(materialId);
        List<SearchAdapter.FragmentDocument> indexedAfterThirdRun = searchAdapter.searchFragments(projectId, null, materialId, null, null);
        assertThat(thirdDbCount).isEqualTo(firstDbCount);
        assertThat(indexedAfterThirdRun).hasSize((int) thirdDbCount);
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
                        .content("{\"name\":\"ES碎片项目-" + System.nanoTime() + "\",\"subject\":\"语文\"}"))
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
            Thread.sleep(120);
        }
        throw new AssertionError("parse job not completed in time");
    }
}
