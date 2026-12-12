package com.teachingagent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.generation.repository.GenerationJobFragmentRepository;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class GenerationSourceSelectionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private GenerationJobFragmentRepository generationJobFragmentRepository;

    @Test
    void shouldResolveSourceSelectionAndPersistSelectionSummaryWithoutBreakingGenerationChain() throws Exception {
        String token = login();
        String projectId = createProject(token);
        String materialId = createMaterial(token, projectId, "selection.pdf", "application/pdf", "selection-content");
        String parseJobId = createParseJob(token, projectId, materialId, false);

        waitParseJobDone(token, parseJobId, Duration.ofSeconds(6));

        MvcResult fragmentList = mockMvc.perform(get("/projects/{projectId}/fragments", projectId)
                        .header("Authorization", "Bearer " + token)
                        .queryParam("materialId", materialId))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode firstFragment = objectMapper.readTree(fragmentList.getResponse().getContentAsString())
                .path("data").path("items").get(0);
        String snippet = firstFragment.path("snippet").asText();
        String fragmentKeyword = snippet.substring(0, Math.min(2, snippet.length()));

        MvcResult createJob = mockMvc.perform(post("/projects/{projectId}/generation-jobs", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title":"选材课件",
                                  "outputType":"COURSEWARE",
                                  "contentProfile":{"lessonTitle":"古诗","subject":"语文"},
                                  "sourceSelection":{
                                    "mode":"UPLOAD",
                                    "materialIds":["%s"],
                                    "keyword":"%s",
                                    "includeTranscript":true,
                                    "includeReferenceMaterial":true,
                                    "maxFragments":5
                                  }
                                }
                                """.formatted(materialId, fragmentKeyword)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.selectionSummary.keywordRecallUsed").value(true))
                .andExpect(jsonPath("$.data.selectionSummary.materialIds[0]").value(materialId))
                .andExpect(jsonPath("$.data.selectionSummary.searchBackend").value("DB_FALLBACK"))
                .andReturn();
        String generationJobId = read(createJob, "data", "id");

        assertThat(generationJobFragmentRepository.listFragmentIdsByGenerationJobId(generationJobId)).isNotEmpty();

        mockMvc.perform(get("/generation-jobs/{generationJobId}", generationJobId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.selectionSummary.keywordRecallUsed").value(true))
                .andExpect(jsonPath("$.data.selectionSummary.includeTranscript").value(true))
                .andExpect(jsonPath("$.data.selectionSummary.fragmentCount").isNumber())
                .andExpect(jsonPath("$.data.selectionSummary.transcriptCount").isNumber())
                .andExpect(jsonPath("$.data.requestPayload").isString());

        uploadCoursewareSource(token, generationJobId);
        waitGenerationDone(token, generationJobId, Duration.ofSeconds(8));

        mockMvc.perform(get("/generation-jobs/{generationJobId}", generationJobId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.data.artifactCount").value(1))
                .andExpect(jsonPath("$.data.selectionSummary.totalSourceCount").isNumber());
    }

    @Test
    void shouldAutoGenerateSourceAndArtifactForSelectionBasedCoursewareRequest() throws Exception {
        String token = login();
        String projectId = createProject(token);
        String materialId = createMaterial(token, projectId, "auto-selection.pdf", "application/pdf", "selection auto content");
        String parseJobId = createParseJob(token, projectId, materialId, false);

        waitParseJobDone(token, parseJobId, Duration.ofSeconds(6));

        MvcResult createJob = mockMvc.perform(post("/projects/{projectId}/generation-jobs", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title":"自动生成课件",
                                  "outputType":"COURSEWARE",
                                  "contentProfile":{"lessonTitle":"古诗","subject":"语文"},
                                  "sourceSelection":{
                                    "materialIds":["%s"],
                                    "includeReferenceMaterial":true
                                  }
                                }
                                """.formatted(materialId)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.resultSummary").value("pending-ai-source-generation"))
                .andReturn();
        String generationJobId = read(createJob, "data", "id");

        waitGenerationDone(token, generationJobId, Duration.ofSeconds(8));

        mockMvc.perform(get("/generation-jobs/{generationJobId}", generationJobId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.data.artifactCount").value(1));

        mockMvc.perform(get("/generation-jobs/{generationJobId}/sources", generationJobId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].sourceType").value("COURSEWARE_DECK_JSON"))
                .andExpect(jsonPath("$.data.items[0].status").value("PROCESSED"));

        mockMvc.perform(get("/generation-jobs/{generationJobId}/artifacts", generationJobId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].artifactType").value("COURSEWARE_SVG_PAGES"));
    }

    @Test
    void shouldRejectMissingOrIneffectiveSourceSelection() throws Exception {
        String token = login();
        String projectId = createProject(token);

        mockMvc.perform(post("/projects/{projectId}/generation-jobs", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title":"空选材任务",
                                  "outputType":"COURSEWARE",
                                  "contentProfile":{"lessonTitle":"古诗","subject":"语文"}
                                }
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));

        mockMvc.perform(post("/projects/{projectId}/generation-jobs", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title":"无效选材任务",
                                  "outputType":"COURSEWARE",
                                  "contentProfile":{"lessonTitle":"古诗","subject":"语文"},
                                  "sourceSelection":{"materialIds":["mat_missing"],"keyword":"古诗"}
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40402));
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
                        .content("{\"name\":\"选材项目-" + System.nanoTime() + "\",\"subject\":\"语文\"}"))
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
        MvcResult result = mockMvc.perform(post("/projects/{projectId}/parse-jobs", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"materialIds\":[\"" + materialId + "\"],\"options\":{\"mockFail\":" + mockFail + "}}"))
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
                        {"deckTitle":"选材课件","slides":[{"index":1,"layout":"cover","title":"选材课件"}]}
                        """.getBytes()
        );
        mockMvc.perform(multipart("/generation-jobs/{generationJobId}/sources", generationJobId)
                        .file(file)
                        .param("sourceType", "COURSEWARE_DECK_JSON")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated());
    }

    private void waitParseJobDone(String token, String parseJobId, Duration timeout) throws Exception {
        long deadline = System.currentTimeMillis() + timeout.toMillis();
        while (System.currentTimeMillis() < deadline) {
            MvcResult result = mockMvc.perform(get("/parse-jobs/{parseJobId}", parseJobId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn();
            String statusValue = read(result, "data", "status");
            if ("SUCCEEDED".equals(statusValue) || "FAILED".equals(statusValue) || "CANCELED".equals(statusValue)) {
                return;
            }
            Thread.sleep(120);
        }
        throw new AssertionError("parse job not completed in time");
    }

    private void waitGenerationDone(String token, String generationJobId, Duration timeout) throws Exception {
        long deadline = System.currentTimeMillis() + timeout.toMillis();
        while (System.currentTimeMillis() < deadline) {
            MvcResult result = mockMvc.perform(get("/generation-jobs/{generationJobId}", generationJobId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn();
            String statusValue = read(result, "data", "status");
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
