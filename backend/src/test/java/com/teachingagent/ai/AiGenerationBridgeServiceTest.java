package com.teachingagent.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.ai.provider.AiProviderRouter;
import com.teachingagent.ai.provider.MockAiGenerationProvider;
import com.teachingagent.ai.service.AiGenerationBridgeService;
import com.teachingagent.ai.service.AiRequestAssembler;
import com.teachingagent.fragment.entity.FragmentEntity;
import com.teachingagent.generation.dto.GenerationInputContext;
import com.teachingagent.generation.dto.GenerationSelectionSummary;
import com.teachingagent.generation.entity.GenerationJobEntity;
import com.teachingagent.generation.entity.GenerationSourceEntity;
import com.teachingagent.generation.pipeline.quality.AiOutputNormalizer;
import com.teachingagent.generation.pipeline.quality.GenerationMetrics;
import com.teachingagent.generation.pipeline.quality.LightweightInspector;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import com.teachingagent.generation.renderer.GenerationRenderRequest;
import com.teachingagent.generation.renderer.RenderedArtifact;
import com.teachingagent.generation.renderer.LocalMockCoursewareRenderer;
import com.teachingagent.generation.pipeline.quality.SlideOutlineInspector;
import com.teachingagent.ai.service.SlideDeckGenerationService;
import com.teachingagent.generation.renderer.pptmaster.PptMasterClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.teachingagent.material.entity.MaterialEntity;
import com.teachingagent.project.entity.ProjectEntity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AiGenerationBridgeServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final AiOutputNormalizer normalizer = new AiOutputNormalizer(objectMapper);
    private final LightweightInspector inspector = new LightweightInspector(objectMapper);
    private final GenerationMetrics generationMetrics = new GenerationMetrics(new SimpleMeterRegistry());
    private final AiProviderRouter router = new AiProviderRouter(new MockAiGenerationProvider(objectMapper));
    private final AiGenerationBridgeService service = new AiGenerationBridgeService(
            router,
            new AiRequestAssembler(objectMapper),
            objectMapper,
            normalizer,
            inspector,
            generationMetrics,
            new SlideOutlineInspector(),
            new SlideDeckGenerationService(router, stubPptMasterClient(objectMapper), generationMetrics, objectMapper, 2, 2)
    );

    static PptMasterClient stubPptMasterClient(ObjectMapper objectMapper) {
        return new PptMasterClient("http://localhost:1", "", 1000, 1000, 10, 100, "stub", objectMapper);
    }

    @Test
    void shouldGenerateSlideDeckJsonConsumableByCoursewareRenderer() throws Exception {
        GenerationInputContext context = coursewareContext();

        var draft = service.generateCoursewareSource(context);

        assertThat(draft.sourceType()).isEqualTo("COURSEWARE_DECK_JSON");
        assertThat(draft.mimeType()).isEqualTo("application/json");
        JsonNode deck = objectMapper.readTree(draft.content());
        assertThat(deck.path("template").asText()).isEqualTo("maynooth-light@1");
        assertThat(deck.path("slides")).hasSize(deck.path("outline").path("slides").size());
        assertThat(deck.path("slides").get(0).path("layout").asText()).isEqualTo("cover");
        for (JsonNode slide : deck.path("slides")) {
            assertThat(SlideOutlineInspector.LAYOUTS).contains(slide.path("layout").asText());
            assertThat(slide.path("title").asText()).isNotBlank();
        }

        RenderedArtifact artifact = new LocalMockCoursewareRenderer(objectMapper).render(new GenerationRenderRequest(
                context.generationJob(),
                source(draft.sourceType(), draft.fileName()),
                draft.content()
        ));
        assertThat(artifact.artifactType()).isEqualTo("COURSEWARE_SVG_PAGES");
        assertThat(objectMapper.readTree(artifact.content()).path("pages")).hasSize(deck.path("slides").size());
    }

    private static final String KEY_POINTS = """
            {"lessonOutline": {"deckTitle": "Minimizing DFAs", "language": "en", "slides": [
              {"index": 1, "layout": "cover", "title": "Minimizing DFAs", "points": ["CS310 · Week 5"]},
              {"index": 2, "layout": "content", "title": "Why minimize a DFA", "points": ["Fewer states"]},
              {"index": 3, "layout": "two_column", "title": "Hopcroft's partition algorithm", "points": ["Split groups"]},
              {"index": 4, "layout": "closing", "title": "Questions?", "points": ["Next: Flex"]}]}}
            """;

    private GenerationInputContext keyPointContext(int pageCount) throws Exception {
        GenerationInputContext base = coursewareContext();
        return new GenerationInputContext(base.project(), base.generationJob(), base.selectedMaterials(),
                base.selectedFragments(), base.selectedTranscriptSegmentIds(), objectMapper.readTree(KEY_POINTS),
                objectMapper.readTree("{\"pageCount\":" + pageCount + "}"), base.selectionSummary());
    }

    @Test
    void expandsTeacherKeyPointsIntoMoreSlidesKeepingTheirTitles() throws Exception {
        var draft = service.generateCoursewareSource(keyPointContext(10));

        JsonNode slides = objectMapper.readTree(draft.content()).path("slides");
        assertThat(slides).hasSize(10);
        List<String> titles = new java.util.ArrayList<>();
        slides.forEach(slide -> titles.add(slide.path("title").asText()));
        assertThat(titles.get(0)).isEqualTo("Minimizing DFAs");
        assertThat(titles.get(1)).isEqualTo("Why minimize a DFA");
        assertThat(titles).contains("Hopcroft's partition algorithm").last().isEqualTo("Questions?");
        assertThat(draft.warnings()).doesNotContain("Could not split the key points into more slides; used one slide per key point.");
    }

    @Test
    void dropsAnExtraSummaryOrClosingSlideInsteadOfFailing() throws Exception {
        var twoClosings = new MockAiGenerationProvider(objectMapper) {
            @Override
            public com.teachingagent.ai.dto.AiSlideOutlineResponse generateSlideOutline(
                    com.teachingagent.ai.dto.AiCoursewareGenerateRequest request) {
                var outline = objectMapper.createObjectNode();
                var slides = outline.putArray("slides");
                int[] keyPoints = {1, 2, 2, 3, 3, 3, 4, 4};
                for (int keyPoint : keyPoints) {
                    slides.addObject().put("layout", keyPoint == 1 ? "cover" : keyPoint == 4 ? "closing" : "content")
                            .put("title", "T" + keyPoint).put("keyPoint", keyPoint).putArray("points").add("p");
                }
                return new com.teachingagent.ai.dto.AiSlideOutlineResponse(true, outline, null, List.of(), null, null);
            }
        };
        var twoRouter = new AiProviderRouter(twoClosings);
        var bridge = new AiGenerationBridgeService(twoRouter, new AiRequestAssembler(objectMapper), objectMapper,
                normalizer, inspector, generationMetrics, new SlideOutlineInspector(),
                new SlideDeckGenerationService(twoRouter, stubPptMasterClient(objectMapper), generationMetrics, objectMapper, 2, 2));

        var draft = bridge.generateCoursewareSource(keyPointContext(7));

        JsonNode slides = objectMapper.readTree(draft.content()).path("slides");
        assertThat(slides).hasSize(7);
        assertThat(slides.get(6).path("title").asText()).isEqualTo("Questions?");
        assertThat(draft.warnings()).doesNotContain("Could not split the key points into more slides; used one slide per key point.");
    }

    @Test
    void usesOneSlidePerKeyPointWhenTheExpansionIsBroken() throws Exception {
        var broken = new MockAiGenerationProvider(objectMapper) {
            @Override
            public com.teachingagent.ai.dto.AiSlideOutlineResponse generateSlideOutline(
                    com.teachingagent.ai.dto.AiCoursewareGenerateRequest request) {
                var outline = objectMapper.createObjectNode();
                outline.putArray("slides").addObject().put("layout", "content").put("title", "Only one")
                        .put("keyPoint", 2).putArray("points").add("p");
                return new com.teachingagent.ai.dto.AiSlideOutlineResponse(true, outline, null, List.of(), null, null);
            }
        };
        var brokenRouter = new AiProviderRouter(broken);
        var withBrokenModel = new AiGenerationBridgeService(brokenRouter, new AiRequestAssembler(objectMapper), objectMapper,
                normalizer, inspector, generationMetrics, new SlideOutlineInspector(),
                new SlideDeckGenerationService(brokenRouter, stubPptMasterClient(objectMapper), generationMetrics, objectMapper, 2, 2));

        var draft = withBrokenModel.generateCoursewareSource(keyPointContext(10));

        assertThat(objectMapper.readTree(draft.content()).path("slides")).hasSize(4);
        assertThat(draft.warnings()).contains("Could not split the key points into more slides; used one slide per key point.");
    }

    private GenerationInputContext coursewareContext() throws Exception {
        ProjectEntity project = project();
        GenerationJobEntity job = job("SLIDE_DECK", "COURSEWARE", "古诗课件");
        return new GenerationInputContext(
                project,
                job,
                List.of(material()),
                List.of(fragment()),
                List.of(),
                objectMapper.readTree("{\"language\":\"zh-CN\",\"tone\":\"teaching\"}"),
                objectMapper.readTree("{\"slideCountHint\":\"6\"}"),
                new GenerationSelectionSummary(
                        List.of("mat_1"), List.of("frag_1"), List.of(), List.of(),
                        false, true, false, null, 1, 1, 0, 2, List.of(), "EXPLICIT_SELECTION", "ELASTICSEARCH"
                )
        );
    }

    private ProjectEntity project() {
        ProjectEntity project = new ProjectEntity();
        project.setId("proj_1");
        project.setName("古诗词导学");
        project.setSubject("语文");
        project.setGradeLevel("七年级");
        project.setSemester("上学期");
        project.setChapterTitle("古诗三首");
        project.setDescription("项目描述");
        project.setTags("[\"语文\",\"古诗\"]");
        return project;
    }

    private GenerationJobEntity job(String jobType, String outputType, String title) {
        GenerationJobEntity job = new GenerationJobEntity();
        job.setId("gj_1");
        job.setJobType(jobType);
        job.setOutputType(outputType);
        job.setTitle(title);
        job.setStatus("PENDING");
        job.setCreatedBy("usr_1");
        return job;
    }

    private MaterialEntity material() {
        MaterialEntity material = new MaterialEntity();
        material.setId("mat_1");
        material.setMaterialType("DOCUMENT");
        material.setTitle("教材节选");
        material.setFileName("lesson.pdf");
        material.setFileType("pdf");
        material.setMimeType("application/pdf");
        material.setLanguage("zh");
        material.setParseStatus("PARSED");
        material.setDescription("资料描述");
        material.setTags("教材,重点");
        material.setPageCount(12);
        return material;
    }

    private FragmentEntity fragment() {
        FragmentEntity fragment = new FragmentEntity();
        fragment.setId("frag_1");
        fragment.setMaterialId("mat_1");
        fragment.setMaterialTitle("教材节选");
        fragment.setSourceType("DOCUMENT");
        fragment.setFragmentType("PARAGRAPH");
        fragment.setSequenceNo(1);
        fragment.setSnippet("通过意象赏析引导学生理解诗人的情感。");
        fragment.setContentSummary("意象赏析");
        fragment.setContentText("通过意象赏析引导学生理解诗人的情感。");
        fragment.setAnchorJson("{\"page\":2}");
        fragment.setLocationLabel("第2页");
        fragment.setPageNumber(2);
        fragment.setScore(0.95);
        return fragment;
    }

    private GenerationSourceEntity source(String sourceType, String fileName) {
        GenerationSourceEntity source = new GenerationSourceEntity();
        source.setSourceType(sourceType);
        source.setFileName(fileName);
        return source;
    }
}
