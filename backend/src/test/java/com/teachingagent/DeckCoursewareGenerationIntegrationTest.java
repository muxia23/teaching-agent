package com.teachingagent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.teachingagent.ai.dto.AiSemesterPlanResponse;
import com.teachingagent.ai.support.TestAiHttpServer;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.boot.test.mock.mockito.SpyBean;
import com.teachingagent.ai.dto.AiSlideContentRequest;
import com.teachingagent.ai.provider.AiProviderRouter;
import com.teachingagent.infra.adapter.ObjectStorageAdapter;
import com.teachingagent.preference.PreferenceJudge;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Slides end to end: mock AI outline + slide content -> COURSEWARE_DECK_JSON -> pptmaster render
 * -> COURSEWARE_PPTX + COURSEWARE_SVG_PAGES. Uses a fake pptmaster-service by default; set
 * PPTMASTER_E2E_BASE_URL (and PPTMASTER_E2E_TOKEN) to run against a real one.
 */
@SpringBootTest(properties = {
        "app.providers.courseware-renderer=pptmaster",
        "app.pptmaster.poll-interval-ms=50"
})
@AutoConfigureMockMvc
class DeckCoursewareGenerationIntegrationTest {

    private static final String REAL_URL = System.getenv("PPTMASTER_E2E_BASE_URL");
    private static final String TOPIC = System.getenv().getOrDefault("DECK_E2E_TOPIC", "Red-Black Trees");
    private static final AtomicInteger CHECKS = new AtomicInteger();
    private static final TestAiHttpServer FAKE = REAL_URL == null || REAL_URL.isBlank() ? startFake() : null;

    @DynamicPropertySource
    static void pptmaster(DynamicPropertyRegistry registry) {
        registry.add("app.pptmaster.base-url", () -> FAKE != null ? FAKE.baseUrl() : REAL_URL);
        registry.add("app.pptmaster.token", () -> FAKE != null ? "fake" : System.getenv().getOrDefault("PPTMASTER_E2E_TOKEN", ""));
    }

    @AfterAll
    static void stopFake() {
        if (FAKE != null) {
            FAKE.close();
        }
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @SpyBean
    private AiProviderRouter aiProviderRouter;

    @SpyBean
    private ObjectStorageAdapter objectStorageAdapter;
    @MockBean
    private PreferenceJudge preferenceJudge;

    @Test
    void shouldImportSemesterDraftAllWeeksAndGenerateFromEditedOutline() throws Exception {
        String token = login();
        String authorization = "Bearer " + token;
        String source = "Compare search strategies.\nWeek 1: Binary Search Trees\nWeek 2: Balanced Trees";
        MockMultipartFile upload = new MockMultipartFile("file", "syllabus.txt", "text/plain",
                source.getBytes(StandardCharsets.UTF_8));
        MvcResult imported = mockMvc.perform(multipart("/courses").file(upload)
                        .param("name", "CS210 Algorithms").param("semester", "2026 Autumn")
                        .header("Authorization", authorization))
                .andExpect(status().isCreated()).andReturn();
        String courseId = read(imported, "data", "id");
        JsonNode review = waitCourse(authorization, courseId, "REVIEW");
        assertThat(review.path("sourceText").asText()).isEqualTo(source);
        assertThat(review.path("goals").path("weeks").get(0).path("topic").asText()).isEqualTo("Binary Search Trees");
        assertThat(review.path("weeks")).isEmpty();

        ObjectNode partialPlan = objectMapper.createObjectNode();
        partialPlan.putArray("weeks").addObject().put("week", 1);
        Mockito.doReturn(new AiSemesterPlanResponse(true, partialPlan, List.of(), null, null))
                .when(aiProviderRouter).generateSemesterPlan(Mockito.argThat(request -> request.confirmedGoals() != null));
        mockMvc.perform(post("/courses/{id}/outline-jobs", courseId).header("Authorization", authorization))
                .andExpect(status().isOk());
        JsonNode failed = waitCourse(authorization, courseId, "DRAFT_FAILED");
        assertThat(failed.path("weeks")).isEmpty();
        assertThat(failed.path("errorMessage").asText()).contains("16 weeks");
        Mockito.doCallRealMethod().when(aiProviderRouter)
                .generateSemesterPlan(Mockito.argThat(request -> request.confirmedGoals() != null));

        MvcResult start = mockMvc.perform(post("/courses/{id}/outline-jobs", courseId)
                        .header("Authorization", authorization))
                .andExpect(status().isOk()).andReturn();
        String task = read(start, "data", "taskId");
        assertThat(task).isNotEqualTo(failed.path("taskId").asText());
        mockMvc.perform(post("/courses/{id}/outline-jobs", courseId).header("Authorization", authorization))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.taskId").value(task));
        JsonNode ready = waitCourse(authorization, courseId, "READY");
        assertThat(ready.path("weeks")).hasSize(16);
        assertThat(ready.path("weeks").get(15).path("week").asInt()).isEqualTo(16);

        String first = openSemesterWeek(authorization, courseId, 1);
        assertThat(openSemesterWeek(authorization, courseId, 1)).isEqualTo(first);
        String second = openSemesterWeek(authorization, courseId, 2);
        JsonNode before = getLessonOutline(authorization, first);
        JsonNode otherBefore = getLessonOutline(authorization, second);
        ObjectNode outline = before.path("outline").deepCopy();
        var slides = (com.fasterxml.jackson.databind.node.ArrayNode) outline.path("slides");
        ObjectNode moved = (ObjectNode) slides.remove(2);
        moved.put("title", "Trace a teacher's example").putArray("points").add("Compare two paths");
        slides.insert(1, moved);
        ObjectNode request = objectMapper.createObjectNode().put("title", "Week 1 Slides").put("outputType", "COURSEWARE");
        request.putObject("contentProfile").put("lessonTitle", "Binary Search Trees")
                .put("lessonOutlineRevision", before.path("revision").asInt()).set("lessonOutline", outline);
        request.putObject("sourceSelection").put("mode", "AI_AUTO");
        request.putObject("renderOptions").put("pageCount", 12);

        MvcResult submitted = mockMvc.perform(post("/projects/{id}/generation-jobs", first)
                        .header("Authorization", authorization).contentType(MediaType.APPLICATION_JSON)
                        .content(request.toString()))
                .andExpect(status().isAccepted()).andReturn();
        JsonNode done = waitGenerationDone(token, read(submitted, "data", "id"), Duration.ofSeconds(FAKE != null ? 15 : 600));
        assertThat(done.path("status").asText()).as(done.toString()).isEqualTo("SUCCEEDED");
        assertThat(done.path("primaryArtifact").path("artifactType").asText()).isEqualTo("COURSEWARE_PPTX");
        // The outline's rows are key points; the deck keeps the teacher's page count and splits them into slides.
        assertThat(done.path("renderOptions").path("pageCount").asInt()).isEqualTo(12);
        Mockito.verify(aiProviderRouter, Mockito.times(1)).generateSlideOutline(Mockito.argThat(call ->
                call.contentProfile().path("lessonOutline").path("slides").get(1).path("title").asText()
                        .equals("Trace a teacher's example")));
        var calls = ArgumentCaptor.forClass(AiSlideContentRequest.class);
        Mockito.verify(aiProviderRouter, Mockito.atLeast(12)).generateSlideContent(calls.capture());
        assertThat(calls.getAllValues()).anySatisfy(call ->
                assertThat(call.outlineSlide().path("title").asText()).isEqualTo("Trace a teacher's example (cont.)"));
        // Each slide was saved as it was written, with its preview.
        String jobId = read(submitted, "data", "id");
        mockMvc.perform(get("/generation-jobs/{id}/slides", jobId).header("Authorization", authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(12))
                .andExpect(jsonPath("$.data.written").value(12))
                .andExpect(jsonPath("$.data.slides[1].title").value("Trace a teacher's example"))
                .andExpect(jsonPath("$.data.slides[1].keyPoint").value(2))
                .andExpect(jsonPath("$.data.slides[?(@.status != 'DONE')]").isEmpty());
        mockMvc.perform(get("/generation-jobs/{id}/slides/{index}", jobId, 2).header("Authorization", authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DONE"))
                .andExpect(jsonPath("$.data.svg").isNotEmpty());
        assertThat(calls.getAllValues()).anySatisfy(call -> {
            assertThat(call.outlineSlide().path("index").asInt()).isEqualTo(2);
            assertThat(call.outlineSlide().path("title").asText()).isEqualTo("Trace a teacher's example");
            assertThat(call.outlineSlide().path("points").get(0).asText()).isEqualTo("Compare two paths");
        });
        if (FAKE == null) {
            byte[] pptx = download(token, done.path("primaryArtifact").path("artifactId").asText());
            try (XMLSlideShow show = new XMLSlideShow(new ByteArrayInputStream(pptx))) {
                assertThat(show.getSlides()).hasSize(12);
                assertThat(show.getSlides().get(1).getTitle()).isEqualTo("Trace a teacher's example");
            }
        }
        JsonNode saved = getLessonOutline(authorization, first);
        assertThat(saved.path("revision").asInt()).isEqualTo(2);
        assertThat(saved.path("outline").path("slides").get(1).path("title").asText()).isEqualTo("Trace a teacher's example");
        assertThat(getLessonOutline(authorization, second)).isEqualTo(otherBefore);
        mockMvc.perform(post("/projects/{id}/generation-jobs", first)
                        .header("Authorization", authorization).contentType(MediaType.APPLICATION_JSON)
                        .content(request.toString()))
                .andExpect(status().isConflict());
    }

    @Test
    void lessonsOfACourseSearchTheSharedCourseLibrary() throws Exception {
        String token = login();
        String authorization = "Bearer " + token;
        String source = "Week 1: Binary Search Trees\nWeek 2: Balanced Trees";
        MvcResult imported = mockMvc.perform(multipart("/courses")
                        .param("name", "CS220 Library Course").param("semester", "2026 Autumn")
                        .param("text", source).header("Authorization", authorization))
                .andExpect(status().isCreated()).andReturn();
        String courseId = read(imported, "data", "id");
        waitCourse(authorization, courseId, "REVIEW");
        mockMvc.perform(post("/courses/{id}/outline-jobs", courseId).header("Authorization", authorization))
                .andExpect(status().isOk());
        waitCourse(authorization, courseId, "READY");

        String library = read(mockMvc.perform(post("/courses/{id}/library", courseId)
                .header("Authorization", authorization)).andExpect(status().isOk()).andReturn(), "data", "id");
        assertThat(read(mockMvc.perform(post("/courses/{id}/library", courseId)
                .header("Authorization", authorization)).andExpect(status().isOk()).andReturn(), "data", "id"))
                .isEqualTo(library);
        mockMvc.perform(get("/courses/{id}", courseId).header("Authorization", authorization))
                .andExpect(jsonPath("$.data.libraryProjectId").value(library));
        String projects = mockMvc.perform(get("/projects").param("pageSize", "100").header("Authorization", authorization))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(projects).doesNotContain(library);

        String material = createMaterial(token, library, "binary-search-trees.txt", "text/plain",
                "A binary search tree keeps smaller keys on the left and larger keys on the right.");
        String other = createMaterial(token, library, "sorting.txt", "text/plain", "Merge sort splits an array in half.");
        waitParseJobDone(token, createParseJob(token, library, material, false), Duration.ofSeconds(30));
        waitParseJobDone(token, createParseJob(token, library, other, false), Duration.ofSeconds(30));

        String week = openSemesterWeek(authorization, courseId, 1);
        ObjectNode request = objectMapper.createObjectNode().put("title", "Week 1 Slides").put("outputType", "COURSEWARE");
        request.putObject("contentProfile").put("lessonTitle", "Binary Search Trees");
        request.putObject("sourceSelection").put("mode", "AI_AUTO");
        request.putObject("renderOptions").put("pageCount", 5);
        Mockito.clearInvocations(aiProviderRouter);
        MvcResult submitted = mockMvc.perform(post("/projects/{id}/generation-jobs", week)
                        .header("Authorization", authorization).contentType(MediaType.APPLICATION_JSON)
                        .content(request.toString()))
                .andExpect(status().isAccepted()).andReturn();
        JsonNode done = waitGenerationDone(token, read(submitted, "data", "id"), Duration.ofSeconds(FAKE != null ? 15 : 600));
        assertThat(done.path("status").asText()).as(done.toString()).isEqualTo("SUCCEEDED");

        var calls = ArgumentCaptor.forClass(AiSlideContentRequest.class);
        Mockito.verify(aiProviderRouter, Mockito.atLeastOnce()).generateSlideContent(calls.capture());
        // The test parser writes passages that carry the file name, so "binary-search-trees.txt" matches the topic.
        assertThat(calls.getValue().deck().selectedFragments())
                .isNotEmpty()
                .allSatisfy(fragment -> assertThat(fragment.materialId()).isEqualTo(material));
    }

    @Test
    void aCutOffSemesterDraftKeepsItsWeeksAndRedraftsOnlyTheMissingOnes() throws Exception {
        String authorization = "Bearer " + login();
        MvcResult imported = mockMvc.perform(multipart("/courses")
                        .param("name", "CS240 Cut-off Course").param("semester", "2026 Autumn")
                        .param("text", "Week 1: Lexing\nWeek 2: Parsing").header("Authorization", authorization))
                .andExpect(status().isCreated()).andReturn();
        String courseId = read(imported, "data", "id");
        waitCourse(authorization, courseId, "REVIEW");

        java.util.concurrent.atomic.AtomicBoolean followUpsFail = new java.util.concurrent.atomic.AtomicBoolean(true);
        List<com.teachingagent.ai.dto.AiSemesterPlanRequest> requests =
                java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        Mockito.doAnswer(invocation -> {
            com.teachingagent.ai.dto.AiSemesterPlanRequest request = invocation.getArgument(0);
            requests.add(request);
            if (request.onlyWeeks() != null && followUpsFail.get()) {
                return new AiSemesterPlanResponse(false, null, List.of(), "AI_OPENAI_COMPAT_INVALID_RESPONSE", "cut off");
            }
            AiSemesterPlanResponse full = (AiSemesterPlanResponse) invocation.callRealMethod();
            if (request.onlyWeeks() == null) {
                // an answer cut off after week 12
                var weeks = (com.fasterxml.jackson.databind.node.ArrayNode) full.plan().path("weeks");
                while (weeks.size() > 12) {
                    weeks.remove(weeks.size() - 1);
                }
            }
            return full;
        }).when(aiProviderRouter).generateSemesterPlan(Mockito.argThat(request -> request.confirmedGoals() != null));
        try {
            mockMvc.perform(post("/courses/{id}/outline-jobs", courseId).header("Authorization", authorization))
                    .andExpect(status().isOk());
            JsonNode failed = waitCourse(authorization, courseId, "DRAFT_FAILED");
            assertThat(failed.path("errorMessage").asText())
                    .contains("Drafted 12 of the 16 weeks").contains("[13, 14, 15, 16]");
            // one full call, then batches of 8 (one) and 4 (one) for weeks 13-16
            assertThat(requests).hasSize(3);
            assertThat(requests.get(1).onlyWeeks()).containsExactly(13, 14, 15, 16);
            assertThat(requests.get(1).draftedWeeks()).hasSize(12);
            assertThat(requests.get(1).draftedWeeks().get(0).path("keyPoints")).isNotEmpty();

            followUpsFail.set(false);
            requests.clear();
            mockMvc.perform(post("/courses/{id}/outline-jobs", courseId).header("Authorization", authorization))
                    .andExpect(status().isOk());
            JsonNode ready = waitCourse(authorization, courseId, "READY");
            assertThat(ready.path("weeks")).hasSize(16);
            assertThat(requests).hasSize(1);
            assertThat(requests.get(0).onlyWeeks()).containsExactly(13, 14, 15, 16);
        } finally {
            Mockito.doCallRealMethod().when(aiProviderRouter)
                    .generateSemesterPlan(Mockito.argThat(request -> request.confirmedGoals() != null));
        }
    }

    @Test
    void confirmedTeacherPreferencesReachTheSlidePrompts() throws Exception {
        String token = login();
        String authorization = "Bearer " + token;
        MvcResult imported = mockMvc.perform(multipart("/courses")
                        .param("name", "CS230 Preference Course").param("semester", "2026 Autumn")
                        .param("text", "Week 1: Hash Tables\nWeek 2: Heaps").header("Authorization", authorization))
                .andExpect(status().isCreated()).andReturn();
        String courseId = read(imported, "data", "id");
        waitCourse(authorization, courseId, "REVIEW");
        mockMvc.perform(post("/courses/{id}/outline-jobs", courseId).header("Authorization", authorization))
                .andExpect(status().isOk());
        waitCourse(authorization, courseId, "READY");
        String week = openSemesterWeek(authorization, courseId, 1);

        String four = "Keep each slide to at most four bullet points.";
        Mockito.when(preferenceJudge.judge(Mockito.anyString(), Mockito.contains("bullets max"), Mockito.anyList()))
                .thenReturn(new PreferenceJudge.Verdict(true, true, "high", "density", four, "NEW", null));
        JsonNode first = signal(authorization, week, "Too wordy. Four bullets max on every slide, please.");
        assertThat(first.path("relation").asText()).isEqualTo("NEW");
        assertThat(first.path("courseId").asText()).isEqualTo(courseId);
        mockMvc.perform(get("/preferences").header("Authorization", authorization))
                .andExpect(jsonPath("$.data.pending[?(@.id == '" + first.path("id").asText() + "')]").exists());

        JsonNode saved = resolve(authorization, first.path("id").asText(), "ACCEPT_COURSE");
        JsonNode preference = find(saved.path("preferences"), four);
        assertThat(preference.path("courseId").asText()).isEqualTo(courseId);
        assertThat(preference.path("active").asBoolean()).isTrue();
        mockMvc.perform(post("/preference-candidates/{id}/resolve", first.path("id").asText())
                        .header("Authorization", authorization).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"ACCEPT\"}"))
                .andExpect(status().isConflict());

        // Said again: counted, nothing new to confirm.
        Mockito.when(preferenceJudge.judge(Mockito.anyString(), Mockito.contains("again"), Mockito.anyList()))
                .thenReturn(new PreferenceJudge.Verdict(true, true, "high", "density", four, "DUPLICATE",
                        preference.path("id").asText()));
        JsonNode again = signal(authorization, week, "Again: four bullets at most");
        assertThat(again.isNull() || again.isMissingNode()).as(again.toString()).isTrue();

        ObjectNode request = objectMapper.createObjectNode().put("title", "Week 1 Slides").put("outputType", "COURSEWARE");
        request.putObject("contentProfile").put("lessonTitle", "Hash Tables");
        request.putObject("sourceSelection").put("mode", "AI_AUTO");
        request.putObject("renderOptions").put("pageCount", 5);
        Mockito.clearInvocations(aiProviderRouter);
        MvcResult submitted = mockMvc.perform(post("/projects/{id}/generation-jobs", week)
                        .header("Authorization", authorization).contentType(MediaType.APPLICATION_JSON)
                        .content(request.toString()))
                .andExpect(status().isAccepted()).andReturn();
        JsonNode done = waitGenerationDone(token, read(submitted, "data", "id"), Duration.ofSeconds(FAKE != null ? 15 : 600));
        assertThat(done.path("status").asText()).as(done.toString()).isEqualTo("SUCCEEDED");
        var calls = ArgumentCaptor.forClass(AiSlideContentRequest.class);
        Mockito.verify(aiProviderRouter, Mockito.atLeastOnce()).generateSlideContent(calls.capture());
        JsonNode inPrompt = calls.getValue().deck().contentProfile().path("teacherPreferences");
        assertThat(inPrompt.get(0).path("statement").asText()).isEqualTo(four);
        assertThat(inPrompt.get(0).path("scope").asText()).isEqualTo("this course");

        // A conflicting preference replaces the old one in the old one's scope.
        String six = "Slides may hold up to six detailed bullet points.";
        Mockito.when(preferenceJudge.judge(Mockito.anyString(), Mockito.contains("more detail"), Mockito.anyList()))
                .thenReturn(new PreferenceJudge.Verdict(true, true, "high", "density", six, "CONFLICT",
                        preference.path("id").asText()));
        JsonNode conflict = signal(authorization, week, "I want more detail on each slide, six points is fine");
        assertThat(conflict.path("relation").asText()).isEqualTo("CONFLICT");
        assertThat(conflict.path("related").path("statement").asText()).isEqualTo(four);
        JsonNode after = resolve(authorization, conflict.path("id").asText(), "ACCEPT");
        assertThat(find(after.path("preferences"), four).path("active").asBoolean()).isFalse();
        assertThat(find(after.path("preferences"), six).path("courseId").asText()).isEqualTo(courseId);

        String sixId = find(after.path("preferences"), six).path("id").asText();
        mockMvc.perform(put("/preferences/{id}", sixId).header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"statement\":\"Up to five bullet points per slide.\",\"active\":true}"))
                .andExpect(status().isOk());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/preferences/{id}", sixId)
                        .header("Authorization", authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.preferences[?(@.id == '" + sixId + "')]").doesNotExist());
    }

    private JsonNode signal(String authorization, String projectId, String text) throws Exception {
        ObjectNode body = objectMapper.createObjectNode().put("projectId", projectId).put("text", text)
                .put("source", "revision");
        MvcResult result = mockMvc.perform(post("/preferences/signals").header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON).content(body.toString()))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
    }

    private JsonNode resolve(String authorization, String candidateId, String action) throws Exception {
        MvcResult result = mockMvc.perform(post("/preference-candidates/{id}/resolve", candidateId)
                        .header("Authorization", authorization).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"" + action + "\"}"))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
    }

    private static JsonNode find(JsonNode preferences, String statement) {
        for (JsonNode item : preferences) {
            if (statement.equals(item.path("statement").asText())) {
                return item;
            }
        }
        throw new AssertionError("No preference '" + statement + "' in " + preferences);
    }

    private String openSemesterWeek(String authorization, String courseId, int week) throws Exception {
        return read(mockMvc.perform(post("/courses/{id}/weeks/{week}/lesson", courseId, week)
                .header("Authorization", authorization)).andExpect(status().isOk()).andReturn(), "data", "id");
    }

    private JsonNode getLessonOutline(String authorization, String projectId) throws Exception {
        MvcResult result = mockMvc.perform(get("/projects/{id}/lesson-outline", projectId)
                        .header("Authorization", authorization)).andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
    }

    private JsonNode waitCourse(String authorization, String id, String expected) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        JsonNode data;
        do {
            MvcResult result = mockMvc.perform(get("/courses/{id}", id)
                            .header("Authorization", authorization)).andExpect(status().isOk()).andReturn();
            data = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
            String state = data.path("status").asText();
            if (!state.equals("PARSING") && !state.equals("DRAFTING")) {
                assertThat(state).as(data.toString()).isEqualTo(expected);
                return data;
            }
            Thread.sleep(50);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("Semester task timed out: " + data);
    }

    @Test
    void shouldGenerateEditablePptxAndSvgPreviewFromMockAi() throws Exception {
        CHECKS.set(0);
        String token = login();
        String projectId = createProject(token);
        String materialId = createMaterial(token, projectId, "deck-selection.pdf", "application/pdf", TOPIC + " lecture notes");
        String parseJobId = createParseJob(token, projectId, materialId, false);
        waitParseJobDone(token, parseJobId, Duration.ofSeconds(6));

        MvcResult createJob = mockMvc.perform(post("/projects/{projectId}/generation-jobs", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title":"%1$s",
                                  "outputType":"COURSEWARE",
                                  "contentProfile":{"lessonTitle":"%1$s","subject":"Computer Science"},
                                  "sourceSelection":{"materialIds":["%2$s"],"includeReferenceMaterial":true},
                                  "renderOptions":{"pageCount":7,"includeAgenda":true,"includeSummary":true}
                                }
                                """.formatted(TOPIC, materialId)))
                .andExpect(status().isAccepted())
                .andReturn();
        String generationJobId = read(createJob, "data", "id");

        JsonNode done = waitGenerationDone(token, generationJobId, Duration.ofSeconds(FAKE != null ? 15 : 600));
        assertThat(done.path("status").asText()).as(done.toString()).isEqualTo("SUCCEEDED");
        assertThat(done.path("primaryArtifact").path("artifactType").asText()).isEqualTo("COURSEWARE_PPTX");

        MvcResult sources = mockMvc.perform(get("/generation-jobs/{generationJobId}/sources", generationJobId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].sourceType").value("COURSEWARE_DECK_JSON"))
                .andReturn();
        assertThat(sources.getResponse().getContentAsString()).isNotBlank();

        MvcResult artifacts = mockMvc.perform(get("/generation-jobs/{generationJobId}/artifacts", generationJobId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode items = objectMapper.readTree(artifacts.getResponse().getContentAsString()).path("data").path("items");
        assertThat(items).hasSize(2);
        JsonNode pptx = byType(items, "COURSEWARE_PPTX");
        JsonNode pages = byType(items, "COURSEWARE_SVG_PAGES");
        assertThat(pptx.path("versionNo").asInt()).isEqualTo(pages.path("versionNo").asInt());

        byte[] pptxBytes = download(token, pptx.path("id").asText());
        byte[] pagesBytes = download(token, pages.path("id").asText());
        JsonNode pageList = objectMapper.readTree(pagesBytes).path("pages");
        if (FAKE != null) {
            assertThat(pageList).hasSize(7);
            assertThat(CHECKS.get()).isEqualTo(7);
            assertThat(new String(pptxBytes)).isEqualTo("PK-fake");
        } else {
            try (XMLSlideShow show = new XMLSlideShow(new ByteArrayInputStream(pptxBytes))) {
                // a real model may land one page off the requested count; previews must match the deck
                assertThat(show.getSlides()).hasSize(pageList.size());
                assertThat(show.getSlides().get(0).getSlideLayout().getName()).isEqualTo("Cover");
            }
            Path out = Path.of(System.getProperty("java.io.tmpdir"), "deck-e2e-" + TOPIC.replaceAll("\\W+", "-") + ".pptx");
            Files.write(out, pptxBytes);
            Files.write(Path.of(out.toString().replace(".pptx", ".pages.json")), pagesBytes);
            System.out.println("[deck-e2e] wrote " + out);
        }
    }

    @Test
    void shouldEditRewriteInsertDeleteAndMoveSlidesAsNewVersions() throws Exception {
        Assumptions.assumeTrue(FAKE != null, "slide edits run against the fake pptmaster-service");
        String token = login();
        String projectId = createProject(token, "CS353FZ Graph Algorithms");
        String materialId = createMaterial(token, projectId, "deck-edit.pdf", "application/pdf", "graph traversal notes");
        waitParseJobDone(token, createParseJob(token, projectId, materialId, false), Duration.ofSeconds(6));
        MvcResult createJob = mockMvc.perform(post("/projects/{projectId}/generation-jobs", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Graphs","outputType":"COURSEWARE",
                                 "contentProfile":{"lessonTitle":"Graphs","subject":"Computer Science"},
                                 "sourceSelection":{"materialIds":["%s"],"includeReferenceMaterial":true},
                                 "renderOptions":{"pageCount":7,"includeAgenda":true,"includeSummary":true}}
                                """.formatted(materialId)))
                .andExpect(status().isAccepted())
                .andReturn();
        JsonNode done = waitGenerationDone(token, read(createJob, "data", "id"), Duration.ofSeconds(15));
        assertThat(done.path("status").asText()).as(done.toString()).isEqualTo("SUCCEEDED");
        String pptxId = done.path("primaryArtifact").path("artifactId").asText();
        MvcResult jobArtifacts = mockMvc.perform(get("/generation-jobs/{generationJobId}/artifacts", done.path("id").asText())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        int firstVersion = byType(objectMapper.readTree(jobArtifacts.getResponse().getContentAsString())
                .path("data").path("items"), "COURSEWARE_PPTX").path("versionNo").asInt();

        JsonNode deck = deck(token, pptxId);
        assertThat(deck.path("slides")).hasSize(7);
        String secondTitle = deck.path("slides").get(1).path("title").asText();

        // A: teacher edits slide 3's text
        var edited = (com.fasterxml.jackson.databind.node.ObjectNode) deck.path("slides").get(2).deepCopy();
        edited.put("title", "Edited by the teacher");
        edited.put("layout", "cover"); // ignored: text edits keep the layout
        JsonNode v1 = revise(token, projectId, objectMapper.createObjectNode()
                .put("baseArtifactId", pptxId).put("operation", "edit").put("index", 3).set("slide", edited));
        String v1Pptx = byType(v1.path("artifacts"), "COURSEWARE_PPTX").path("id").asText();
        assertThat(byType(v1.path("artifacts"), "COURSEWARE_PPTX").path("versionNo").asInt()).isEqualTo(firstVersion + 1);
        JsonNode afterEdit = deck(token, v1Pptx);
        assertThat(afterEdit.path("slides").get(2).path("title").asText()).isEqualTo("Edited by the teacher");
        assertThat(afterEdit.path("slides").get(2).path("layout").asText()).isEqualTo(deck.path("slides").get(2).path("layout").asText());
        assertThat(deck(token, pptxId).path("slides").get(2).path("title").asText()).isNotEqualTo("Edited by the teacher");

        // B: AI rewrites slide 3 from the edited version
        JsonNode v2 = revise(token, projectId, objectMapper.createObjectNode()
                .put("baseArtifactId", v1Pptx).put("operation", "rewrite").put("index", 3)
                .put("instruction", "Use a student course-selection system as the example"));
        String v2Pptx = byType(v2.path("artifacts"), "COURSEWARE_PPTX").path("id").asText();
        assertThat(v2.path("slideCount").asInt()).isEqualTo(7);
        assertThat(deck(token, v2Pptx).path("slides").get(2).toString()).contains("course-selection");
        // the rewrite saw the materials selected for the original generation and the deck as it stands
        ArgumentCaptor<AiSlideContentRequest> captor = ArgumentCaptor.forClass(AiSlideContentRequest.class);
        Mockito.verify(aiProviderRouter, Mockito.atLeastOnce()).generateSlideContent(captor.capture());
        AiSlideContentRequest sent = captor.getValue();
        assertThat(sent.teacherInstruction()).contains("course-selection");
        assertThat(sent.previousSlide().path("title").asText()).isEqualTo("Edited by the teacher");
        assertThat(sent.deck().selectedMaterials()).extracting(m -> m.materialId()).contains(materialId);
        assertThat(sent.deck().contentProfile().path("currentDeck")).hasSize(7);
        assertThat(sent.deck().contentProfile().path("currentDeck").get(2).path("title").asText())
                .isEqualTo("Edited by the teacher");

        // B, limited to one part: only that part changes
        JsonNode beforePart = deck(token, v2Pptx).path("slides").get(3);
        String part = null;
        for (var names = beforePart.path("slots").fieldNames(); names.hasNext(); ) {
            String name = names.next();
            if (!beforePart.path("slots").path(name).toString().contains("\"svg\"")) {
                part = name;
                break;
            }
        }
        JsonNode v2b = revise(token, projectId, objectMapper.createObjectNode()
                .put("baseArtifactId", v2Pptx).put("operation", "rewrite").put("index", 4).put("part", part)
                .put("instruction", "Mention breadth-first search explicitly"));
        v2Pptx = byType(v2b.path("artifacts"), "COURSEWARE_PPTX").path("id").asText();
        JsonNode afterPart = deck(token, v2Pptx).path("slides").get(3);
        assertThat(afterPart.path("slots").path(part).toString()).contains("breadth-first search");
        assertThat(afterPart.path("title")).isEqualTo(beforePart.path("title"));
        assertThat(afterPart.path("notes")).isEqualTo(beforePart.path("notes"));
        for (var names = beforePart.path("slots").fieldNames(); names.hasNext(); ) {
            String name = names.next();
            if (!name.equals(part)) {
                assertThat(afterPart.path("slots").path(name)).isEqualTo(beforePart.path("slots").path(name));
            }
        }

        // C: insert after slide 2, delete slide 1, move slide 2 to 5
        JsonNode v3 = revise(token, projectId, objectMapper.createObjectNode()
                .put("baseArtifactId", v2Pptx).put("operation", "insert").put("index", 2)
                .put("layout", "content").put("instruction", "Adjacency list versus adjacency matrix"));
        String v3Pptx = byType(v3.path("artifacts"), "COURSEWARE_PPTX").path("id").asText();
        JsonNode afterInsert = deck(token, v3Pptx);
        assertThat(afterInsert.path("slides")).hasSize(8);
        assertThat(afterInsert.path("slides").get(2).toString()).contains("Adjacency list");
        assertThat(objectMapper.readTree(download(token, byType(v3.path("artifacts"), "COURSEWARE_SVG_PAGES").path("id").asText()))
                .path("pages")).hasSize(8);

        JsonNode v4 = revise(token, projectId, objectMapper.createObjectNode()
                .put("baseArtifactId", v3Pptx).put("operation", "delete").put("index", 1));
        String v4Pptx = byType(v4.path("artifacts"), "COURSEWARE_PPTX").path("id").asText();
        JsonNode afterDelete = deck(token, v4Pptx);
        assertThat(afterDelete.path("slides")).hasSize(7);
        assertThat(afterDelete.path("slides").get(0).path("title").asText()).isEqualTo(secondTitle);

        JsonNode v5 = revise(token, projectId, objectMapper.createObjectNode()
                .put("baseArtifactId", v4Pptx).put("operation", "move").put("index", 1).put("toIndex", 5));
        JsonNode afterMove = deck(token, byType(v5.path("artifacts"), "COURSEWARE_PPTX").path("id").asText());
        assertThat(afterMove.path("slides").get(4).path("title").asText()).isEqualTo(secondTitle);
        for (int i = 0; i < afterMove.path("slides").size(); i++) {
            assertThat(afterMove.path("slides").get(i).path("index").asInt()).isEqualTo(i + 1);
        }
        assertThat(byType(v5.path("artifacts"), "COURSEWARE_PPTX").path("versionNo").asInt()).isEqualTo(firstVersion + 6);

        // the newest edit becomes the main slides version
        mockMvc.perform(get("/projects/{projectId}/version-preferences", projectId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.family == 'COURSEWARE')].artifactId")
                        .value(byType(v5.path("artifacts"), "COURSEWARE_PPTX").path("id").asText()));

        // invalid requests are explained
        mockMvc.perform(post("/projects/{projectId}/deck-revisions", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"baseArtifactId\":\"" + pptxId + "\",\"operation\":\"rewrite\",\"index\":3}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value("Describe what the slide should say."));
    }

    @Test
    void shouldKeepSlideEditsInADraftUntilTheTeacherSaves() throws Exception {
        Assumptions.assumeTrue(FAKE != null, "slide edits run against the fake pptmaster-service");
        String token = login();
        String projectId = createProject(token, "CS353FZ Sorting Draft");
        String materialId = createMaterial(token, projectId, "deck-draft.pdf", "application/pdf", "sorting notes");
        waitParseJobDone(token, createParseJob(token, projectId, materialId, false), Duration.ofSeconds(6));
        MvcResult createJob = mockMvc.perform(post("/projects/{projectId}/generation-jobs", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Sorting","outputType":"COURSEWARE",
                                 "contentProfile":{"lessonTitle":"Sorting","subject":"Computer Science"},
                                 "sourceSelection":{"materialIds":["%s"],"includeReferenceMaterial":true},
                                 "renderOptions":{"pageCount":7,"includeAgenda":true,"includeSummary":true}}
                                """.formatted(materialId)))
                .andExpect(status().isAccepted())
                .andReturn();
        JsonNode done = waitGenerationDone(token, read(createJob, "data", "id"), Duration.ofSeconds(15));
        assertThat(done.path("status").asText()).as(done.toString()).isEqualTo("SUCCEEDED");
        String pptxId = done.path("primaryArtifact").path("artifactId").asText();
        int artifactsBefore = artifactCount(token, projectId);
        JsonNode original = deck(token, pptxId);
        assertThat(draftCall(token, "GET", projectId, "", null, 200).isNull()).isTrue();

        // two changes go into the draft, not the version list
        var edited = (com.fasterxml.jackson.databind.node.ObjectNode) original.path("slides").get(2).deepCopy();
        edited.put("title", "Draft title");
        JsonNode first = draftCall(token, "POST", projectId, "/changes", objectMapper.createObjectNode()
                .put("baseArtifactId", pptxId).put("operation", "edit").put("index", 3).set("slide", edited), 200);
        assertThat(first.path("changeCount").asInt()).isEqualTo(1);
        assertThat(first.path("canUndo").asBoolean()).isTrue();
        assertThat(first.path("lastChange").asText()).isEqualTo("Edited slide 3");
        assertThat(first.path("deck").path("slides").get(2).path("title").asText()).isEqualTo("Draft title");
        assertThat(first.path("pages").path("pages")).hasSize(7);
        JsonNode second = draftCall(token, "POST", projectId, "/changes", objectMapper.createObjectNode()
                .put("baseArtifactId", pptxId).put("operation", "delete").put("index", 1), 200);
        assertThat(second.path("changeCount").asInt()).isEqualTo(2);
        assertThat(second.path("deck").path("slides")).hasSize(6);
        assertThat(second.path("deck").path("slides").get(1).path("title").asText()).isEqualTo("Draft title");
        assertThat(artifactCount(token, projectId)).isEqualTo(artifactsBefore);
        assertThat(deck(token, pptxId)).isEqualTo(original);
        // the draft survives a reload
        assertThat(draftCall(token, "GET", projectId, "", null, 200).path("changeCount").asInt()).isEqualTo(2);

        // undo steps back to the previous change; redo applies it again
        JsonNode undone = draftCall(token, "POST", projectId, "/undo", null, 200);
        assertThat(undone.path("changeCount").asInt()).isEqualTo(1);
        assertThat(undone.path("canRedo").asBoolean()).isTrue();
        assertThat(undone.path("nextRedo").asText()).isEqualTo("Deleted slide 1");
        assertThat(undone.path("deck").path("slides")).hasSize(7);
        assertThat(undone.path("pages").path("pages")).hasSize(7);
        JsonNode redone = draftCall(token, "POST", projectId, "/redo", null, 200);
        assertThat(redone.path("changeCount").asInt()).isEqualTo(2);
        assertThat(redone.path("canRedo").asBoolean()).isFalse();
        assertThat(redone.path("deck").path("slides")).hasSize(6);
        draftCall(token, "POST", projectId, "/redo", null, 409);
        draftCall(token, "POST", projectId, "/undo", null, 200);

        // save creates exactly one new version, which becomes the main one
        JsonNode saved = draftCall(token, "POST", projectId, "/save", null, 200);
        String savedPptx = byType(saved.path("artifacts"), "COURSEWARE_PPTX").path("id").asText();
        assertThat(deck(token, savedPptx).path("slides").get(2).path("title").asText()).isEqualTo("Draft title");
        assertThat(deck(token, savedPptx).path("slides")).hasSize(7);
        assertThat(artifactCount(token, projectId)).isEqualTo(artifactsBefore + 2);
        assertThat(draftCall(token, "GET", projectId, "", null, 200).isNull()).isTrue();
        mockMvc.perform(get("/projects/{projectId}/version-preferences", projectId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.family == 'COURSEWARE')].artifactId").value(savedPptx));

        // with every change undone the draft keeps only redo steps and cannot be saved
        draftCall(token, "POST", projectId, "/changes", objectMapper.createObjectNode()
                .put("baseArtifactId", savedPptx).put("operation", "move").put("index", 1).put("toIndex", 2), 200);
        JsonNode empty = draftCall(token, "POST", projectId, "/undo", null, 200);
        assertThat(empty.path("changeCount").asInt()).isZero();
        assertThat(empty.path("canUndo").asBoolean()).isFalse();
        assertThat(empty.path("canRedo").asBoolean()).isTrue();
        assertThat(empty.path("deck").isNull()).isTrue();
        draftCall(token, "POST", projectId, "/save", null, 409);
        // ...and a change on another version simply starts a new draft there
        draftCall(token, "POST", projectId, "/changes", objectMapper.createObjectNode()
                .put("baseArtifactId", pptxId).put("operation", "move").put("index", 1).put("toIndex", 2), 200);
        // a draft with unsaved changes blocks changes based on another version until discarded
        draftCall(token, "POST", projectId, "/changes", objectMapper.createObjectNode()
                .put("baseArtifactId", savedPptx).put("operation", "move").put("index", 1).put("toIndex", 2), 409);
        draftCall(token, "DELETE", projectId, "", null, 200);
        assertThat(draftCall(token, "GET", projectId, "", null, 200).isNull()).isTrue();
        assertThat(artifactCount(token, projectId)).isEqualTo(artifactsBefore + 2);
        draftCall(token, "POST", projectId, "/undo", null, 409);

        // undo, save and discard leave no draft files behind
        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        Mockito.verify(objectStorageAdapter, Mockito.atLeastOnce())
                .upload(keys.capture(), Mockito.any(), Mockito.any());
        var draftKeys = keys.getAllValues().stream().filter(key -> key.contains("/deck-drafts/")).toList();
        assertThat(draftKeys).hasSize(12); // 4 changes x (deck json, pptx, pages)
        for (String key : draftKeys) {
            assertThat(objectStorageAdapter.exists("mock://teaching-materials/" + key)).as(key).isFalse();
        }
    }

    @Test
    void shouldRememberEachTeachersAutoSaveChoicePerLesson() throws Exception {
        String token = login();
        String projectId = createProject(token, "CS353FZ Settings");
        String url = "/projects/" + projectId + "/deck-settings";
        mockMvc.perform(get(url).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.autoSave").value(false));
        for (boolean value : new boolean[]{true, true, false, true}) {
            mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(url)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"autoSave\":" + value + "}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.autoSave").value(value));
        }
        mockMvc.perform(get(url).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.autoSave").value(true));
        String other = createProject(token, "CS353FZ Settings Other");
        mockMvc.perform(get("/projects/" + other + "/deck-settings").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.autoSave").value(false));
    }

    private JsonNode draftCall(String token, String method, String projectId, String path, JsonNode body,
                               int expectedStatus) throws Exception {
        String url = "/projects/" + projectId + "/deck-draft" + path;
        var builder = switch (method) {
            case "GET" -> get(url);
            case "DELETE" -> org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(url);
            default -> post(url);
        };
        builder.header("Authorization", "Bearer " + token);
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        }
        MvcResult result = mockMvc.perform(builder).andReturn();
        String response = result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(result.getResponse().getStatus()).as(response).isEqualTo(expectedStatus);
        return objectMapper.readTree(response).path("data");
    }

    private int artifactCount(String token, String projectId) throws Exception {
        MvcResult result = mockMvc.perform(get("/projects/{projectId}/artifacts", projectId)
                        .param("pageSize", "100")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("pageInfo").path("total").asInt();
    }

    private JsonNode deck(String token, String artifactId) throws Exception {
        MvcResult result = mockMvc.perform(get("/artifacts/{artifactId}/deck", artifactId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8)).path("data");
    }

    private JsonNode revise(String token, String projectId, JsonNode body) throws Exception {
        MvcResult result = mockMvc.perform(post("/projects/{projectId}/deck-revisions", projectId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andReturn();
        String response = result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(result.getResponse().getStatus()).as(response).isEqualTo(200);
        return objectMapper.readTree(response).path("data");
    }

    private byte[] download(String token, String artifactId) throws Exception {
        MvcResult link = mockMvc.perform(get("/artifacts/{artifactId}/access-link", artifactId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        String url = objectMapper.readTree(link.getResponse().getContentAsString()).path("data").path("url").asText();
        return mockMvc.perform(get(url)).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
    }

    private JsonNode byType(JsonNode items, String type) {
        for (JsonNode item : items) {
            if (type.equals(item.path("artifactType").asText())) {
                return item;
            }
        }
        throw new AssertionError("artifact type not found: " + type);
    }

    private static TestAiHttpServer startFake() {
        try {
            TestAiHttpServer server = new TestAiHttpServer();
            AtomicInteger slides = new AtomicInteger();
            server.stub("/v1/check", exchange -> {
                TestAiHttpServer.body(exchange);
                CHECKS.incrementAndGet();
                TestAiHttpServer.write(exchange, 200, "{\"passed\":true,\"issues\":[],\"svg\":\"<svg/>\"}");
            });
            server.stub("/v1/render", exchange -> {
                String body = TestAiHttpServer.body(exchange);
                int count = new ObjectMapper().readTree(body).path("slides").size();
                slides.set(count);
                TestAiHttpServer.write(exchange, 200, "{\"jobId\":\"j1\"}");
            });
            server.stub("/v1/render/j1", exchange -> TestAiHttpServer.write(exchange, 200, "{\"status\":\"done\"}"));
            server.stub("/v1/render/j1/result", exchange -> {
                StringBuilder pages = new StringBuilder();
                for (int i = 1; i <= slides.get(); i++) {
                    pages.append(i > 1 ? "," : "").append("{\"index\":").append(i).append(",\"svg\":\"<svg/>\"}");
                }
                String pptx = Base64.getEncoder().encodeToString("PK-fake".getBytes());
                TestAiHttpServer.write(exchange, 200, "{\"pptx\":\"" + pptx + "\",\"pages\":[" + pages + "],\"warnings\":[]}");
            });
            return server;
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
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
        return createProject(token, "CS353FZ Data Structures");
    }

    private String createProject(String token, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/projects")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"subject\":\"Computer Science\"}"))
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

    private JsonNode waitGenerationDone(String token, String generationJobId, Duration timeout) throws Exception {
        long deadline = System.currentTimeMillis() + timeout.toMillis();
        while (System.currentTimeMillis() < deadline) {
            MvcResult result = mockMvc.perform(get("/generation-jobs/{generationJobId}", generationJobId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn();
            String statusValue = read(result, "data", "status");
            if ("SUCCEEDED".equals(statusValue) || "FAILED".equals(statusValue) || "CANCELED".equals(statusValue)) {
                return objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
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
