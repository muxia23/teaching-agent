package com.teachingagent.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.teachingagent.ai.dto.AiCoursewareGenerateRequest;
import com.teachingagent.ai.dto.AiSlideContentRequest;
import com.teachingagent.ai.dto.AiSlideContentResponse;
import com.teachingagent.ai.provider.AiProviderRouter;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.common.exception.ServiceUnreachableException;
import com.teachingagent.generation.pipeline.quality.GenerationMetrics;
import com.teachingagent.generation.pipeline.quality.SlideOutlineInspector;
import com.teachingagent.generation.renderer.pptmaster.PptMasterClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Turns a checked slide outline into per-slide slot content. Each slide is checked by
 * pptmaster-service; failing slides are sent back to the model with the issues, up to
 * {@code app.ai.slide-max-refine} times. Any slide still failing fails the whole deck.
 */
@Service
public class SlideDeckGenerationService {

    public static final String TEMPLATE_VERSION = PptMasterClient.TEMPLATE + "@1";
    static final String CONTENT_TYPE = "slide-content-json";
    private static final Logger log = LoggerFactory.getLogger(SlideDeckGenerationService.class);

    private final AiProviderRouter aiProviderRouter;
    private final PptMasterClient pptMasterClient;
    private final GenerationMetrics generationMetrics;
    private final ObjectMapper objectMapper;
    private final int concurrency;
    private final int maxRefine;

    public SlideDeckGenerationService(AiProviderRouter aiProviderRouter,
                                      PptMasterClient pptMasterClient,
                                      GenerationMetrics generationMetrics,
                                      ObjectMapper objectMapper,
                                      @Value("${app.ai.slide-concurrency:4}") int concurrency,
                                      @Value("${app.ai.slide-max-refine:2}") int maxRefine) {
        this.aiProviderRouter = aiProviderRouter;
        this.pptMasterClient = pptMasterClient;
        this.generationMetrics = generationMetrics;
        this.objectMapper = objectMapper;
        this.concurrency = Math.max(1, concurrency);
        this.maxRefine = Math.max(0, maxRefine);
    }

    public ObjectNode buildDeck(AiCoursewareGenerateRequest request, JsonNode outline, List<String> warnings) {
        return buildDeck(request, outline, warnings, SlideProgressListener.NONE);
    }

    /**
     * Writes every slide of the outline. Slides of one key point are written in order, each seeing the
     * ones before it; different key points run in parallel. A slide that still fails after its retries
     * is kept (or replaced by a placeholder) with {@code needsFix}, so it never fails the whole deck.
     */
    public ObjectNode buildDeck(AiCoursewareGenerateRequest request, JsonNode outline, List<String> warnings,
                                SlideProgressListener listener) {
        JsonNode outlineSlides = outline.path("slides");
        String deckTitle = firstNonBlank(outline.path("deckTitle").asText(""),
                request.generation() == null ? null : request.generation().title(), "Slides");
        int total = outlineSlides.size();
        ArrayNode planned = objectMapper.createArrayNode();
        for (int i = 0; i < total; i++) {
            planned.add(withIndex(outlineSlides.get(i), i + 1));
        }
        listener.planned(planned);
        List<List<JsonNode>> groups = groups(planned);
        List<String> slideWarnings = Collections.synchronizedList(new ArrayList<>());
        JsonNode[] slides = new JsonNode[total];
        ExecutorService executor = Executors.newFixedThreadPool(Math.min(concurrency, Math.max(groups.size(), 1)));
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (List<JsonNode> group : groups) {
                futures.add(executor.submit(() -> {
                    ArrayNode earlier = objectMapper.createArrayNode();
                    for (JsonNode outlineSlide : group) {
                        Written written = writeSlide(request, deckTitle, outlineSlide, total, earlier, slideWarnings);
                        slides[outlineSlide.path("index").asInt() - 1] = written.slide();
                        earlier.add(written.slide());
                        listener.finished(written.slide(), written.svg(), written.needsFix());
                    }
                    return null;
                }));
            }
            for (Future<?> future : futures) {
                future.get();
            }
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof AppException appException) {
                throw appException;
            }
            if (ServiceUnreachableException.isCause(cause)) {
                throw new ServiceUnreachableException("课件逐页生成失败: " + cause.getMessage());
            }
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "课件逐页生成失败: " + cause.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "课件逐页生成被中断");
        } finally {
            executor.shutdownNow();
        }
        warnings.addAll(slideWarnings);

        ObjectNode deck = objectMapper.createObjectNode();
        deck.put("template", TEMPLATE_VERSION);
        deck.put("deckTitle", deckTitle);
        deck.put("footer", footer(request, deckTitle));
        deck.put("language", outline.path("language").asText("en"));
        deck.set("outline", outline);
        ArrayNode array = deck.putArray("slides");
        for (JsonNode slide : slides) {
            array.add(slide);
        }
        return deck;
    }

    /** Consecutive slides with the same keyPoint form one group; a slide without one is its own group. */
    static List<List<JsonNode>> groups(JsonNode slides) {
        List<List<JsonNode>> groups = new ArrayList<>();
        int previous = -1;
        for (JsonNode slide : slides) {
            int keyPoint = slide.path("keyPoint").asInt(0);
            if (keyPoint <= 0 || keyPoint != previous || groups.isEmpty()) {
                groups.add(new ArrayList<>());
            }
            groups.get(groups.size() - 1).add(slide);
            previous = keyPoint;
        }
        return groups;
    }

    record Written(ObjectNode slide, String svg, boolean needsFix) {}

    /** One deck slide; after the retries it is kept or replaced by a placeholder and marked needsFix. */
    private Written writeSlide(AiCoursewareGenerateRequest request, String deckTitle, JsonNode outlineSlide,
                               int total, JsonNode earlier, List<String> warnings) {
        int page = outlineSlide.path("index").asInt();
        try {
            return generateSlide(request, deckTitle, outlineSlide, total, warnings, null, null,
                    earlier.isEmpty() ? null : earlier.deepCopy(), null);
        } catch (SlideNotWritten ex) {
            log.warn("slide {} needs fixing: {}", page, ex.getMessage());
            warnings.add("slide " + page + ": needs fixing (" + ex.getMessage() + ")");
            if (ex.lastSlide != null && ex.lastSvg != null && !ex.lastSvg.isBlank()) {
                ObjectNode kept = ex.lastSlide.deepCopy();
                kept.put("needsFix", true);
                return new Written(kept, ex.lastSvg, true);
            }
            ObjectNode placeholder = placeholder(outlineSlide);
            return new Written(placeholder, check(placeholder).svg(), true);
        }
    }

    /** A plain slide that always lays out: the outline title and points, and a note to rewrite it. */
    ObjectNode placeholder(JsonNode outlineSlide) {
        ObjectNode slide = objectMapper.createObjectNode();
        slide.put("index", outlineSlide.path("index").asInt());
        slide.put("layout", "content");
        String title = outlineSlide.path("title").asText("Slide");
        slide.put("title", title.length() > 60 ? title.substring(0, 60) : title);
        ArrayNode items = slide.putObject("slots").putObject("body").putArray("blocks")
                .addObject().put("type", "bullets").putArray("items");
        int count = 0;
        for (JsonNode point : outlineSlide.path("points")) {
            String text = point.asText("");
            if (!text.isBlank() && count++ < 4) {
                items.add(text.length() > 80 ? text.substring(0, 80) : text);
            }
        }
        items.add("This slide needs rewriting: use Ask AI or Edit text.");
        slide.put("notes", outlineSlide.path("notes").asText(""));
        slide.put("needsFix", true);
        return slide;
    }

    /**
     * Rewrites one slide (or writes a new one when {@code currentSlide} is null) following a
     * teacher's instruction, with the same layout check and refinement loop as deck generation.
     */
    public ObjectNode reviseSlide(AiCoursewareGenerateRequest request, String deckTitle, JsonNode outlineSlide,
                                  int total, JsonNode currentSlide, String instruction, List<String> warnings) {
        return reviseSlide(request, deckTitle, outlineSlide, total, currentSlide, instruction, warnings, null);
    }

    /** Same, sampling at {@code temperature} (null: the configured one), for alternative edit candidates. */
    public ObjectNode reviseSlide(AiCoursewareGenerateRequest request, String deckTitle, JsonNode outlineSlide,
                                  int total, JsonNode currentSlide, String instruction, List<String> warnings,
                                  Double temperature) {
        try {
            return generateSlide(request, deckTitle, withIndex(outlineSlide, outlineSlide.path("index").asInt(1)),
                    total, warnings, currentSlide, instruction, null, temperature).slide();
        } catch (SlideNotWritten ex) {
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, ex.getMessage());
        }
    }

    private AiSlideContentResponse write(AiSlideContentRequest slideRequest, Double temperature) {
        return temperature == null ? aiProviderRouter.generateSlideContent(slideRequest)
                : aiProviderRouter.generateSlideContent(slideRequest, temperature);
    }

    /** A slide that could not be written or laid out; carries the last attempt when there was one. */
    static final class SlideNotWritten extends RuntimeException {
        final ObjectNode lastSlide;
        final String lastSvg;

        SlideNotWritten(String message, ObjectNode lastSlide, String lastSvg) {
            super(message);
            this.lastSlide = lastSlide;
            this.lastSvg = lastSvg;
        }
    }

    private Written generateSlide(AiCoursewareGenerateRequest request, String deckTitle, JsonNode outlineSlide,
                                  int total, List<String> warnings, JsonNode currentSlide, String instruction,
                                  JsonNode earlier, Double temperature) {
        int page = outlineSlide.path("index").asInt();
        JsonNode previousSlide = currentSlide;
        JsonNode previousIssues = null;
        List<PptMasterClient.Issue> lastErrors = List.of();
        ObjectNode lastSlide = null;
        String lastSvg = null;
        for (int attempt = 0; attempt <= maxRefine; attempt++) {
            if (attempt > 0) {
                generationMetrics.recordRefinementAttempt(CONTENT_TYPE);
            }
            AiSlideContentRequest slideRequest = new AiSlideContentRequest(
                    request, deckTitle, outlineSlide, total, previousSlide, previousIssues, instruction, earlier);
            AiSlideContentResponse response = write(slideRequest, temperature);
            if (!usable(response)) {
                // one retry for transient gateway/format failures before giving up on the slide
                log.info("slide {} model call failed, retrying once: {}", page,
                        response == null ? "empty response" : response.errorMessage());
                response = write(slideRequest, temperature);
                if (usable(response)) {
                    warnings.add("slide " + page + ": model call retried");
                }
            }
            if (!usable(response)) {
                String reason = response == null ? "empty response"
                        : firstNonBlank(response.errorMessage(), response.errorCode(), "invalid slide JSON");
                if (response != null && ServiceUnreachableException.isServiceErrorCode(response.errorCode())) {
                    throw new ServiceUnreachableException("第 " + page + " 页内容生成失败: " + reason);
                }
                throw new SlideNotWritten("第 " + page + " 页内容生成失败: " + reason, lastSlide, lastSvg);
            }
            ObjectNode slide = normalize(response.slide(), outlineSlide);
            if (currentSlide == null && instruction == null && request.contentProfile() != null
                    && request.contentProfile().has("lessonOutline")) {
                slide.set("title", outlineSlide.path("title"));
                slide.set("layout", outlineSlide.path("layout"));
            }
            slide.remove("needsFix");
            Checked checked = check(slide);
            if (checked.errors().isEmpty()) {
                if (attempt > 0) {
                    generationMetrics.recordRefinementSuccess(CONTENT_TYPE);
                    warnings.add("slide " + page + ": refined " + attempt + " time(s)");
                }
                return new Written(slide, checked.svg(), false);
            }
            if (attempt == 0) {
                generationMetrics.recordInspectFailure(CONTENT_TYPE);
            } else {
                generationMetrics.recordRefinementFailure(CONTENT_TYPE);
            }
            log.info("slide {} failed layout check (attempt {}): {}", page, attempt + 1, checked.errors());
            lastErrors = checked.errors();
            lastSlide = slide;
            lastSvg = checked.svg();
            previousSlide = slide;
            previousIssues = objectMapper.valueToTree(checked.errors());
        }
        String detail = lastErrors.stream()
                .map(issue -> issue.slot() + ": " + issue.message())
                .reduce((a, b) -> a + "; " + b)
                .orElse("unknown");
        throw new SlideNotWritten("第 " + page + " 页排版检查未通过（已精修 " + maxRefine + " 次）: " + detail,
                lastSlide, lastSvg);
    }

    private static boolean usable(AiSlideContentResponse response) {
        return response != null && response.success() && response.slide() != null && response.slide().isObject();
    }

    record Checked(List<PptMasterClient.Issue> errors, String svg) {}

    private Checked check(ObjectNode slide) {
        if (!pptMasterClient.enabled()) {
            return new Checked(localCheck(slide), null);
        }
        PptMasterClient.CheckResult result = pptMasterClient.check(slide);
        return new Checked(result.issues().stream().filter(PptMasterClient.Issue::isError).toList(), result.svg());
    }

    /** Minimal structural check used when no pptmaster-service is configured (stub renderer). */
    private List<PptMasterClient.Issue> localCheck(ObjectNode slide) {
        List<PptMasterClient.Issue> errors = new ArrayList<>();
        if (!SlideOutlineInspector.LAYOUTS.contains(slide.path("layout").asText())) {
            errors.add(new PptMasterClient.Issue("error", "layout", "unknown layout " + slide.path("layout").asText()));
        }
        if (slide.path("title").asText("").isBlank()) {
            errors.add(new PptMasterClient.Issue("error", "title", "title is required"));
        }
        return errors;
    }

    private ObjectNode normalize(JsonNode raw, JsonNode outlineSlide) {
        ObjectNode slide = raw.deepCopy();
        slide.put("index", outlineSlide.path("index").asInt());
        if (slide.path("layout").asText("").isBlank()) {
            slide.put("layout", outlineSlide.path("layout").asText("content"));
        }
        if (slide.path("title").asText("").isBlank()) {
            slide.put("title", outlineSlide.path("title").asText(""));
        }
        if (!slide.path("slots").isObject()) {
            slide.putObject("slots");
        }
        if (slide.path("notes").asText("").isBlank() && outlineSlide.hasNonNull("notes")) {
            slide.put("notes", outlineSlide.path("notes").asText(""));
        }
        return slide;
    }

    private JsonNode withIndex(JsonNode outlineSlide, int index) {
        ObjectNode copy = outlineSlide.isObject() ? ((ObjectNode) outlineSlide).deepCopy() : objectMapper.createObjectNode();
        copy.put("index", index);
        return copy;
    }

    /** Course line in the page footer: the template is English-only, so Chinese names are skipped. */
    private String footer(AiCoursewareGenerateRequest request, String deckTitle) {
        String name = null;
        if (request.project() != null) {
            name = firstNonBlank(latinOnly(request.project().name()), latinOnly(request.project().subject()), null);
        }
        String footer = name != null ? name : deckTitle;
        return footer.length() > 40 ? footer.substring(0, 40) : footer;
    }

    private static String latinOnly(String value) {
        return value == null || CJK.matcher(value).find() ? null : value;
    }

    private static final java.util.regex.Pattern CJK =
            java.util.regex.Pattern.compile("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\p{IsHangul}\\u3000-\\u303F\\uFF00-\\uFFEF]");

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }
}
