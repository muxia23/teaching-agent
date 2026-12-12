package com.teachingagent.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.ai.dto.AiAnimationGenerateResponse;
import com.teachingagent.ai.dto.AiSlideOutlineResponse;
import com.teachingagent.ai.service.SlideDeckGenerationService;
import com.teachingagent.generation.pipeline.quality.SlideOutlineInspector;
import com.teachingagent.ai.dto.AiGameGenerateResponse;
import com.teachingagent.ai.provider.AiProviderRouter;
import com.teachingagent.ai.service.AiGenerationBridgeService;
import com.teachingagent.ai.service.AiRequestAssembler;
import com.teachingagent.ai.support.AiGenerationTestData;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.common.exception.ServiceUnreachableException;
import com.teachingagent.generation.dto.GenerationInputContext;
import com.teachingagent.generation.pipeline.quality.AiOutputNormalizer;
import com.teachingagent.generation.pipeline.quality.GenerationMetrics;
import com.teachingagent.generation.pipeline.quality.LightweightInspector;
import com.teachingagent.generation.pipeline.quality.QualityReport;
import com.teachingagent.generation.pipeline.quality.RefinementEditor;
import com.teachingagent.generation.pipeline.quality.RefinementSkippedException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@MockitoSettings(strictness = Strictness.LENIENT)
@ExtendWith(MockitoExtension.class)
class AiGenerationBridgeServiceRefinementTest {

    @Mock
    private AiProviderRouter aiProviderRouter;
    @Mock
    private AiRequestAssembler aiRequestAssembler;
    private final ObjectMapper objectMapper = new ObjectMapper();
    @Mock
    private AiOutputNormalizer aiOutputNormalizer;
    @Mock
    private LightweightInspector lightweightInspector;
    private final GenerationMetrics generationMetrics = new GenerationMetrics(new SimpleMeterRegistry());
    @Mock
    private RefinementEditor refinementEditor;
    @Mock
    private SlideDeckGenerationService slideDeckGenerationService;

    private AiGenerationBridgeService service;

    @BeforeEach
    void setUp() {
        service = new AiGenerationBridgeService(aiProviderRouter, aiRequestAssembler, objectMapper,
                aiOutputNormalizer, lightweightInspector, generationMetrics,
                new SlideOutlineInspector(), slideDeckGenerationService);
        service.setRefinementEditor(refinementEditor);
        when(aiProviderRouter.provider()).thenReturn("mock");
    }

    @Test
    void shouldReportAnUnreachableModelAsAServiceProblem() throws Exception {
        GenerationInputContext context = AiGenerationTestData.coursewareContext(objectMapper);
        when(aiProviderRouter.generateSlideOutline(any())).thenReturn(new AiSlideOutlineResponse(false, null,
                null, List.of(), "AI_OPENAI_COMPAT_TIMEOUT", "request timed out"));

        assertThatThrownBy(() -> service.generateCoursewareSource(context))
                .isInstanceOf(ServiceUnreachableException.class);
    }

    @Test
    void shouldNotReportABadModelAnswerAsAServiceProblem() throws Exception {
        GenerationInputContext context = AiGenerationTestData.coursewareContext(objectMapper);
        when(aiProviderRouter.generateSlideOutline(any())).thenReturn(new AiSlideOutlineResponse(false, null,
                null, List.of(), "AI_OPENAI_COMPAT_INVALID_RESPONSE", "not JSON"));

        assertThatThrownBy(() -> service.generateCoursewareSource(context))
                .isInstanceOf(AppException.class)
                .isNotInstanceOf(ServiceUnreachableException.class);
    }

    @Test
    void shouldRefineInvalidSlideOutlineAndPass() throws Exception {
        GenerationInputContext context = AiGenerationTestData.coursewareContext(objectMapper);
        when(aiProviderRouter.generateSlideOutline(any())).thenReturn(new AiSlideOutlineResponse(true,
                objectMapper.readTree("{\"slides\":[{\"layout\":\"hero\",\"title\":\"Intro\"}]}"),
                "summary", List.of(), null, null));
        when(refinementEditor.refine(eq("slide-outline-json"), any(), any(), any()))
                .thenReturn("{\"slides\":[{\"layout\":\"cover\",\"title\":\"Intro\"}]}");
        when(slideDeckGenerationService.buildDeck(any(), any(), any(), any()))
                .thenAnswer(inv -> objectMapper.createObjectNode().put("template", "maynooth-light@1")
                        .set("outline", inv.getArgument(1)));

        var draft = service.generateCoursewareSource(context);

        assertThat(draft.sourceType()).isEqualTo("COURSEWARE_DECK_JSON");
        assertThat(draft.warnings()).contains("ai-refinement-applied");
        assertThat(objectMapper.readTree(draft.content()).path("outline").path("slides").get(0).path("layout").asText())
                .isEqualTo("cover");
    }

    @Test
    void shouldDropAnExtraSummarySlideFromARefinedExpansion() throws Exception {
        GenerationInputContext base = AiGenerationTestData.coursewareContext(objectMapper);
        GenerationInputContext context = new GenerationInputContext(base.project(), base.generationJob(),
                base.selectedMaterials(), base.selectedFragments(), base.selectedTranscriptSegmentIds(),
                objectMapper.readTree("""
                        {"language":"en","lessonOutline":{"deckTitle":"Graphs","slides":[
                          {"title":"Graphs","layout":"cover","points":["Week 10"]},
                          {"title":"Adjacency lists","layout":"content","points":["One list per vertex"]},
                          {"title":"Trade-offs","layout":"summary","points":["Lists for sparse graphs"]}]}}
                        """),
                objectMapper.readTree("{\"pageCount\":5}"), base.selectionSummary());
        // the first expansion misses key point 2, so it is sent back for refinement
        when(aiProviderRouter.generateSlideOutline(any())).thenReturn(new AiSlideOutlineResponse(true,
                objectMapper.readTree(expansion(1, 3)), "summary", List.of(), null, null));
        // the refined expansion covers every key point but gives the summary two slides
        when(refinementEditor.refine(eq("slide-outline-json"), any(), any(), any()))
                .thenReturn(expansion(1, 2, 2, 3, 3));
        when(slideDeckGenerationService.buildDeck(any(), any(), any(), any()))
                .thenAnswer(inv -> objectMapper.createObjectNode().set("outline", inv.getArgument(1)));

        var draft = service.generateCoursewareSource(context);

        assertThat(draft.warnings()).noneMatch(w -> w.startsWith("Could not split the key points"));
        var slides = objectMapper.readTree(draft.content()).path("outline").path("slides");
        assertThat(slides).hasSize(4);
        assertThat(slides.get(3).path("layout").asText()).isEqualTo("summary");
    }

    private static String expansion(int... keyPoints) {
        String[] layouts = {"", "cover", "content", "summary"};
        StringBuilder json = new StringBuilder("{\"deckTitle\":\"Graphs\",\"language\":\"en\",\"slides\":[");
        for (int i = 0; i < keyPoints.length; i++) {
            json.append(i == 0 ? "" : ",").append("{\"index\":").append(i + 1).append(",\"keyPoint\":").append(keyPoints[i])
                    .append(",\"layout\":\"").append(layouts[keyPoints[i]]).append("\",\"title\":\"Slide ").append(i + 1)
                    .append("\",\"points\":[\"A point\"],\"notes\":\"Say it.\"}");
        }
        return json.append("]}").toString();
    }

    @Test
    void shouldFailWhenSlideOutlineStillInvalidAfterRefinement() throws Exception {
        GenerationInputContext context = AiGenerationTestData.coursewareContext(objectMapper);
        when(aiProviderRouter.generateSlideOutline(any())).thenReturn(new AiSlideOutlineResponse(true,
                objectMapper.readTree("{\"slides\":[{\"layout\":\"hero\",\"title\":\"Intro\"}]}"),
                "summary", List.of(), null, null));
        when(refinementEditor.refine(eq("slide-outline-json"), any(), any(), any()))
                .thenReturn("{\"slides\":[{\"layout\":\"hero\",\"title\":\"Intro\"}]}");

        assertThatThrownBy(() -> service.generateCoursewareSource(context))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("slide outline");
        verify(slideDeckGenerationService, never()).buildDeck(any(), any(), any(), any());
    }

    @Test
    void shouldApplyRefinementForGameSpecAndPass() throws Exception {
        GenerationInputContext context = AiGenerationTestData.gameContext(objectMapper);
        when(aiProviderRouter.generateGame(any())).thenReturn(
                new AiGameGenerateResponse(true, objectMapper.readTree("{\"gameType\":\"SINGLE_CHOICE\"}"), "summary", List.of(), null, null)
        );
        when(aiOutputNormalizer.normalizeGameSpec(any())).thenAnswer(inv -> inv.getArgument(0));
        when(lightweightInspector.inspectGameSpec(any()))
                .thenReturn(new QualityReport(false, 50, "missing gameType", List.of("missing gameType")))
                .thenReturn(new QualityReport(true, 90, "ok", List.of()));

        when(refinementEditor.refine(eq("game-spec-json"), any(), any(), any())).thenReturn("{\"gameType\":\"SINGLE_CHOICE\"}");

        var draft = service.generateGameSource(context);

        assertThat(draft.sourceType()).isEqualTo("GAME_SPEC_JSON");
        assertThat(draft.warnings()).contains("ai-refinement-applied");
    }

    @Test
    void shouldApplyRefinementForAnimationSpecAndPass() throws Exception {
        GenerationInputContext context = AiGenerationTestData.animationContext(objectMapper);
        when(aiProviderRouter.generateAnimation(any())).thenReturn(
                new AiAnimationGenerateResponse(true, objectMapper.readTree("{\"animationType\":\"ENTRANCE\"}"), "summary", List.of(), null, null)
        );
        when(aiOutputNormalizer.normalizeAnimationSpec(any())).thenAnswer(inv -> inv.getArgument(0));
        when(lightweightInspector.inspectAnimationSpec(any()))
                .thenReturn(new QualityReport(false, 50, "missing animationType", List.of("missing animationType")))
                .thenReturn(new QualityReport(true, 90, "ok", List.of()));

        when(refinementEditor.refine(eq("animation-spec-json"), any(), any(), any())).thenReturn("{\"animationType\":\"ENTRANCE\"}");

        var draft = service.generateAnimationSource(context);

        assertThat(draft.sourceType()).isEqualTo("ANIMATION_SPEC_JSON");
        assertThat(draft.warnings()).contains("ai-refinement-applied");
    }
}
