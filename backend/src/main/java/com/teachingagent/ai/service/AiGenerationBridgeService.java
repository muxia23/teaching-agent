package com.teachingagent.ai.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.ai.dto.AiAnimationGenerateResponse;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.teachingagent.ai.dto.AiCoursewareGenerateRequest;
import com.teachingagent.ai.dto.AiSlideOutlineResponse;
import com.teachingagent.ai.dto.AiGameGenerateResponse;
import com.teachingagent.ai.provider.AiProviderRouter;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.common.exception.ServiceUnreachableException;
import com.teachingagent.generation.dto.GenerationInputContext;
import com.teachingagent.generation.enums.GenerationSourceType;
import com.teachingagent.generation.pipeline.quality.AiOutputNormalizer;
import com.teachingagent.generation.pipeline.quality.GenerationMetrics;
import com.teachingagent.generation.pipeline.quality.LightweightInspector;
import com.teachingagent.generation.pipeline.quality.QualityReport;
import com.teachingagent.generation.pipeline.quality.RefinementEditor;
import com.teachingagent.generation.pipeline.quality.RefinementSkippedException;
import com.teachingagent.generation.pipeline.quality.SlideOutlineInspector;
import com.teachingagent.generation.renderer.ArtifactFileNameResolver;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class AiGenerationBridgeService {

    private static final Logger log = LoggerFactory.getLogger(AiGenerationBridgeService.class);

    private final AiProviderRouter aiProviderRouter;
    private final AiRequestAssembler aiRequestAssembler;
    private final ObjectMapper objectMapper;
    private final AiOutputNormalizer aiOutputNormalizer;
    private final LightweightInspector lightweightInspector;
    private final GenerationMetrics generationMetrics;
    private final SlideOutlineInspector slideOutlineInspector;
    private final SlideDeckGenerationService slideDeckGenerationService;
    private RefinementEditor refinementEditor;

    public AiGenerationBridgeService(AiProviderRouter aiProviderRouter,
                                     AiRequestAssembler aiRequestAssembler,
                                     ObjectMapper objectMapper,
                                     AiOutputNormalizer aiOutputNormalizer,
                                     LightweightInspector lightweightInspector,
                                     GenerationMetrics generationMetrics,
                                     SlideOutlineInspector slideOutlineInspector,
                                     SlideDeckGenerationService slideDeckGenerationService) {
        this.aiProviderRouter = aiProviderRouter;
        this.aiRequestAssembler = aiRequestAssembler;
        this.objectMapper = objectMapper;
        this.aiOutputNormalizer = aiOutputNormalizer;
        this.lightweightInspector = lightweightInspector;
        this.generationMetrics = generationMetrics;
        this.slideOutlineInspector = slideOutlineInspector;
        this.slideDeckGenerationService = slideDeckGenerationService;
    }

    @Autowired(required = false)
    @Qualifier("circuitBreakerRefinementEditor")
    public void setRefinementEditor(RefinementEditor refinementEditor) {
        this.refinementEditor = refinementEditor;
    }

    public AiGeneratedSourceDraft generateCoursewareSource(GenerationInputContext context) {
        return generateCoursewareSource(context, SlideProgressListener.NONE);
    }

    public AiGeneratedSourceDraft generateCoursewareSource(GenerationInputContext context, SlideProgressListener progress) {
        AiCoursewareGenerateRequest request = aiRequestAssembler.toCoursewareRequest(context);
        JsonNode profile = context.contentProfile();
        JsonNode outline = profile == null ? null : profile.get("lessonOutline");
        List<String> warnings = new ArrayList<>();
        String summary = null;
        if (outline == null) {
            AiSlideOutlineResponse response = aiProviderRouter.generateSlideOutline(request);
            outline = requireJsonObject(response.success(), response.outline(), response.errorCode(), response.errorMessage(), "slide outline");
            warnings.addAll(safeWarnings(response.warnings()));
            summary = response.resultSummary();
            QualityReport report = slideOutlineInspector.inspect(outline, context.renderOptions());
            AtomicReference<JsonNode> outlineRef = new AtomicReference<>(outline);
            report = tryRefineJson("slide-outline-json", outlineRef, report, warnings, context);
            requireQualityReportPassed(report, "slide outline");
            outline = outlineRef.get();
        } else {
            requireQualityReportPassed(slideOutlineInspector.inspect(outline, null), "lesson outline");
            outline = expandKeyPoints(request, context, outline, warnings);
        }
        ObjectNode deck = slideDeckGenerationService.buildDeck(request, outline, warnings, progress);
        return new AiGeneratedSourceDraft(
                GenerationSourceType.COURSEWARE_DECK_JSON.name(),
                ArtifactFileNameResolver.resolve(context.generationJob().getTitle(), null, "courseware-deck", ".json"),
                "application/json",
                writeJson(deck, "slide deck"),
                fallbackSummary(summary, "ai-generated slide deck json via " + aiProviderRouter.provider()),
                warnings
        );
    }

    static final String EXPANSION_FALLBACK_WARNING =
            "Could not split the key points into more slides; used one slide per key point.";

    /**
     * Expands the teacher's key points into slides (one key point may take several). The outline model
     * gets the key points in {@code contentProfile.lessonOutline}; each slide names its key point. The
     * first slide of every key point keeps the teacher's title and layout. When the expansion fails its
     * check even after one refinement, the key points are used as slides, as before.
     */
    private JsonNode expandKeyPoints(AiCoursewareGenerateRequest request, GenerationInputContext context,
                                     JsonNode keyPoints, List<String> warnings) {
        JsonNode expanded = null;
        try {
            AiSlideOutlineResponse response = aiProviderRouter.generateSlideOutline(request);
            if (response != null && response.success() && response.outline() != null && response.outline().isObject()) {
                expanded = response.outline();
            } else if (response != null && ServiceUnreachableException.isServiceErrorCode(response.errorCode())) {
                throw new ServiceUnreachableException("slide outline: " + response.errorMessage());
            }
        } catch (ServiceUnreachableException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            log.warn("Key point expansion call failed: {}", ex.getMessage());
        }
        if (expanded != null) {
            expanded = dropExtraSingleSlides(expanded, keyPoints);
            QualityReport report = slideOutlineInspector.inspectExpansion(expanded, context.renderOptions(), keyPoints);
            AtomicReference<JsonNode> ref = new AtomicReference<>(expanded);
            report = tryRefineJson("slide-outline-json", ref, report, warnings, context);
            if (report.isPassed()) {
                return keepTeacherTitles(ref.get(), keyPoints);
            }
            log.warn("Key point expansion failed its check: {}", report.getIssues());
        }
        warnings.add(EXPANSION_FALLBACK_WARNING);
        return keyPoints;
    }

    private static final java.util.Set<String> SINGLE_SLIDE = java.util.Set.of("cover", "agenda", "summary", "closing");

    /**
     * A cover, agenda, summary or closing key point is one slide; the model sometimes gives it two.
     * Extra slides are dropped instead of failing the whole expansion.
     */
    static JsonNode dropExtraSingleSlides(JsonNode expanded, JsonNode keyPoints) {
        if (!expanded.path("slides").isArray()) {
            return expanded;
        }
        ObjectNode outline = ((ObjectNode) expanded).deepCopy();
        com.fasterxml.jackson.databind.node.ArrayNode kept = outline.putArray("slides");
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (JsonNode slide : expanded.path("slides")) {
            int keyPoint = slide.path("keyPoint").asInt(0);
            JsonNode source = keyPoint > 0 ? keyPoints.path("slides").get(keyPoint - 1) : null;
            boolean single = source != null && SINGLE_SLIDE.contains(source.path("layout").asText(""));
            if (single && !seen.add(keyPoint)) {
                continue;
            }
            kept.add(slide);
        }
        return outline;
    }

    static ObjectNode keepTeacherTitles(JsonNode expanded, JsonNode keyPoints) {
        ObjectNode outline = ((ObjectNode) expanded).deepCopy();
        outline.put("deckTitle", keyPoints.path("deckTitle").asText(outline.path("deckTitle").asText("")));
        int previous = 0;
        int index = 1;
        for (JsonNode node : outline.path("slides")) {
            ObjectNode slide = (ObjectNode) node;
            int keyPoint = slide.path("keyPoint").asInt();
            if (keyPoint != previous) {
                JsonNode source = keyPoints.path("slides").get(keyPoint - 1);
                slide.set("title", source.path("title"));
                slide.set("layout", source.path("layout"));
                previous = keyPoint;
            }
            slide.put("index", index++);
        }
        return outline;
    }

    private static JsonNode keyPoints(GenerationInputContext context) {
        JsonNode profile = context.contentProfile();
        JsonNode outline = profile == null ? null : profile.get("lessonOutline");
        return outline != null && outline.isObject() ? outline : null;
    }

    public AiGeneratedSourceDraft generateGameSource(GenerationInputContext context) {
        AiGameGenerateResponse response = aiProviderRouter.generateGame(aiRequestAssembler.toGameRequest(context));
        JsonNode spec = requireJsonObject(response.success(), response.gameSpec(), response.errorCode(), response.errorMessage(), "game spec");
        List<String> warnings = new ArrayList<>(safeWarnings(response.warnings()));
        spec = aiOutputNormalizer.normalizeGameSpec(spec);
        QualityReport report = lightweightInspector.inspectGameSpec(spec);
        AtomicReference<JsonNode> specRef = new AtomicReference<>(spec);
        report = tryRefineJson("game-spec-json", specRef, report, warnings, context);
        spec = specRef.get();
        requireQualityReportPassed(report, "game spec");
        return new AiGeneratedSourceDraft(
                GenerationSourceType.GAME_SPEC_JSON.name(),
                ArtifactFileNameResolver.resolve(context.generationJob().getTitle(), null, "game-spec", ".json"),
                "application/json",
                writeJson(spec, "game spec"),
                fallbackSummary(response.resultSummary(), "ai-generated game spec json via " + aiProviderRouter.provider()),
                warnings
        );
    }

    public AiGeneratedSourceDraft generateAnimationSource(GenerationInputContext context) {
        AiAnimationGenerateResponse response = aiProviderRouter.generateAnimation(aiRequestAssembler.toAnimationRequest(context));
        JsonNode spec = requireJsonObject(response.success(), response.animationSpec(), response.errorCode(), response.errorMessage(), "animation spec");
        List<String> warnings = new ArrayList<>(safeWarnings(response.warnings()));
        spec = aiOutputNormalizer.normalizeAnimationSpec(spec);
        QualityReport report = lightweightInspector.inspectAnimationSpec(spec);
        AtomicReference<JsonNode> specRef = new AtomicReference<>(spec);
        report = tryRefineJson("animation-spec-json", specRef, report, warnings, context);
        spec = specRef.get();
        requireQualityReportPassed(report, "animation spec");
        return new AiGeneratedSourceDraft(
                GenerationSourceType.ANIMATION_SPEC_JSON.name(),
                ArtifactFileNameResolver.resolve(context.generationJob().getTitle(), null, "animation-spec", ".json"),
                "application/json",
                writeJson(spec, "animation spec"),
                fallbackSummary(response.resultSummary(), "ai-generated animation spec json via " + aiProviderRouter.provider()),
                warnings
        );
    }

    public String provider() {
        return aiProviderRouter.provider();
    }

    private QualityReport tryRefineJson(String contentType, AtomicReference<JsonNode> specRef, QualityReport report,
                                        List<String> warnings, GenerationInputContext context) {
        if (report.isPassed() || refinementEditor == null) {
            return report;
        }
        generationMetrics.recordInspectFailure(contentType);
        Timer.Sample sample = generationMetrics.startTimer();
        generationMetrics.recordRefinementAttempt(contentType);
        try {
            String originalJson = writeJsonString(specRef.get());
            String repaired = refinementEditor.refine(contentType, originalJson, report, buildContextHints(context));
            generationMetrics.recordRefinementDuration(sample, contentType);
            JsonNode repairedSpec = parseJson(repaired, "repaired " + contentType);
            QualityReport newReport;
            if (contentType.equals("game-spec-json")) {
                JsonNode normalized = aiOutputNormalizer.normalizeGameSpec(repairedSpec);
                specRef.set(normalized);
                newReport = lightweightInspector.inspectGameSpec(normalized);
            } else if (contentType.equals("animation-spec-json")) {
                JsonNode normalized = aiOutputNormalizer.normalizeAnimationSpec(repairedSpec);
                specRef.set(normalized);
                newReport = lightweightInspector.inspectAnimationSpec(normalized);
            } else if (contentType.equals("slide-outline-json")) {
                JsonNode keyPoints = keyPoints(context);
                // a refined expansion gets the same clean-up as the first one
                JsonNode refined = keyPoints == null ? repairedSpec : dropExtraSingleSlides(repairedSpec, keyPoints);
                specRef.set(refined);
                newReport = keyPoints == null
                        ? slideOutlineInspector.inspect(refined, context.renderOptions())
                        : slideOutlineInspector.inspectExpansion(refined, context.renderOptions(), keyPoints);
            } else {
                newReport = report;
            }
            if (newReport.isPassed()) {
                generationMetrics.recordRefinementSuccess(contentType);
                warnings.add("ai-refinement-applied");
            } else {
                generationMetrics.recordRefinementFailure(contentType);
            }
            return newReport;
        } catch (RefinementSkippedException ex) {
            generationMetrics.recordRefinementDuration(sample, contentType);
            generationMetrics.recordRefinementFailure(contentType);
            log.warn("Refinement skipped for contentType={} reason={}", contentType, ex.getMessage());
            return report;
        } catch (Exception ex) {
            generationMetrics.recordRefinementDuration(sample, contentType);
            generationMetrics.recordRefinementFailure(contentType);
            log.warn("Refinement failed for contentType={} reason={}", contentType, ex.getMessage());
            return report;
        }
    }

    private Map<String, String> buildContextHints(GenerationInputContext context) {
        Map<String, String> hints = new LinkedHashMap<>();
        if (context.generationJob() != null) {
            putIfNotBlank(hints, "标题", context.generationJob().getTitle());
        }
        if (context.project() != null) {
            putIfNotBlank(hints, "学科", context.project().getSubject());
            putIfNotBlank(hints, "年级", context.project().getGradeLevel());
            putIfNotBlank(hints, "学期", context.project().getSemester());
            putIfNotBlank(hints, "章节", context.project().getChapterTitle());
        }
        return hints;
    }

    private void putIfNotBlank(Map<String, String> map, String key, String value) {
        if (value != null && !value.isBlank()) {
            map.put(key, value);
        }
    }

    private JsonNode requireJsonObject(boolean success, JsonNode value, String errorCode, String errorMessage, String label) {
        if (!success) {
            String message = "AI generation failed for " + label + ": " + summarizeError(errorCode, errorMessage);
            if (ServiceUnreachableException.isServiceErrorCode(errorCode)) {
                throw new ServiceUnreachableException(message);
            }
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, message);
        }
        if (value == null || value.isNull() || !value.isObject() || value.size() == 0) {
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "AI generation returned invalid " + label);
        }
        return value;
    }

    private void requireQualityReportPassed(QualityReport report, String label) {
        if (!report.isPassed()) {
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE,
                    "AI " + label + " quality check failed: " + report.getSummary());
        }
    }

    private byte[] writeJson(JsonNode value, String label) {
        try {
            return objectMapper.writeValueAsBytes(value);
        } catch (IOException ex) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "Failed to serialize AI generated " + label);
        }
    }

    private String writeJsonString(JsonNode value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (IOException ex) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "Failed to serialize JSON for refinement");
        }
    }

    private JsonNode parseJson(String json, String label) {
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException ex) {
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "AI refinement returned invalid " + label);
        }
    }

    private String summarizeError(String errorCode, String errorMessage) {
        if (errorCode == null && errorMessage == null) {
            return "unknown-ai-error";
        }
        if (errorCode == null || errorCode.isBlank()) {
            return errorMessage;
        }
        if (errorMessage == null || errorMessage.isBlank()) {
            return errorCode;
        }
        return errorCode + ": " + errorMessage;
    }

    private String fallbackSummary(String summary, String fallback) {
        return summary == null || summary.isBlank() ? fallback : summary;
    }

    private List<String> safeWarnings(List<String> warnings) {
        return warnings == null ? List.of() : List.copyOf(warnings);
    }
}
