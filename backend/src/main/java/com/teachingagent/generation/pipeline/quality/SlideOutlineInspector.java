package com.teachingagent.generation.pipeline.quality;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Checks a slide outline against the maynooth-light layouts and the job's render options.
 */
@Component
public class SlideOutlineInspector {

    public static final Set<String> LAYOUTS = Set.of(
            "cover", "agenda", "section", "content", "two_column", "diagram", "exercise", "summary", "closing");
    static final int MAX_POINTS = 6;
    static final double PAGE_COUNT_TOLERANCE = 0.2;
    private static final Set<String> SINGLE_SLIDE = Set.of("cover", "agenda", "summary", "closing");
    private static final Map<String, String> TOGGLES = Map.of(
            "includeCover", "cover",
            "includeAgenda", "agenda",
            "includeSummary", "summary",
            "includeExercises", "exercise");

    public QualityReport inspect(JsonNode outline, JsonNode renderOptions) {
        List<String> issues = new ArrayList<>();
        JsonNode slides = outline == null ? null : outline.path("slides");
        if (slides == null || !slides.isArray() || slides.isEmpty()) {
            return new QualityReport(false, 0, "slide outline 检查未通过", List.of("outline.slides must be a non-empty array"));
        }
        Set<String> used = new HashSet<>();
        for (int i = 0; i < slides.size(); i++) {
            JsonNode slide = slides.get(i);
            int page = i + 1;
            String layout = slide.path("layout").asText("");
            if (!LAYOUTS.contains(layout)) {
                issues.add("slide " + page + ": layout '" + layout + "' is not one of " + LAYOUTS);
            } else {
                used.add(layout);
            }
            if (slide.path("title").asText("").isBlank()) {
                issues.add("slide " + page + ": title is required");
            }
            JsonNode points = slide.path("points");
            if (points.isArray() && points.size() > MAX_POINTS) {
                issues.add("slide " + page + ": " + points.size() + " points; use at most " + MAX_POINTS);
            }
        }
        if (renderOptions != null && !renderOptions.isNull()) {
            int requested = renderOptions.path("pageCount").asInt(0);
            if (requested > 0) {
                // ±20%, but never less than one slide: a 4-page deck may come back with 3 or 5
                int allowed = Math.max(1, (int) Math.floor(requested * PAGE_COUNT_TOLERANCE));
                if (Math.abs(slides.size() - requested) > allowed) {
                    issues.add("outline has " + slides.size() + " slides; requested pageCount is " + requested
                            + " (allowed ±" + allowed + ")");
                }
            }
            TOGGLES.forEach((option, layout) -> {
                if (renderOptions.path(option).asBoolean(false) && !used.contains(layout)) {
                    issues.add(option + " is true but no '" + layout + "' slide is present");
                }
            });
        }
        return report(issues);
    }

    /**
     * Checks slides expanded from a teacher's key points: the usual checks, plus every key point is
     * covered, in order, by slides that name it in {@code keyPoint} (1-based), and cover, agenda,
     * summary and closing key points stay one slide each.
     */
    public QualityReport inspectExpansion(JsonNode outline, JsonNode renderOptions, JsonNode keyPoints) {
        QualityReport base = inspect(outline, renderOptions);
        if (outline == null || !outline.path("slides").isArray() || outline.path("slides").isEmpty()) {
            return base;
        }
        List<String> issues = new ArrayList<>(base.getIssues());
        JsonNode points = keyPoints.path("slides");
        int[] counts = new int[points.size() + 1];
        int last = 0;
        JsonNode slides = outline.path("slides");
        for (int i = 0; i < slides.size(); i++) {
            JsonNode value = slides.get(i).path("keyPoint");
            int keyPoint = value.canConvertToInt() ? value.asInt() : 0;
            if (keyPoint < 1 || keyPoint > points.size()) {
                issues.add("slide " + (i + 1) + ": keyPoint must be 1.." + points.size());
                continue;
            }
            if (keyPoint < last) {
                issues.add("slide " + (i + 1) + ": key point " + keyPoint + " comes after key point " + last
                        + "; keep the teacher's order");
            }
            last = Math.max(last, keyPoint);
            counts[keyPoint]++;
        }
        for (int k = 1; k <= points.size(); k++) {
            String layout = points.get(k - 1).path("layout").asText("");
            if (counts[k] == 0) {
                issues.add("key point " + k + " (" + points.get(k - 1).path("title").asText("") + ") has no slide");
            } else if (SINGLE_SLIDE.contains(layout) && counts[k] > 1) {
                issues.add("key point " + k + " is a " + layout + " and must stay one slide, not " + counts[k]);
            }
        }
        return report(issues);
    }

    private static QualityReport report(List<String> issues) {
        boolean passed = issues.isEmpty();
        return new QualityReport(passed, passed ? 100 : Math.max(0, 100 - issues.size() * 15),
                passed ? "slide outline 检查通过" : "slide outline 检查未通过，发现 " + issues.size() + " 个问题", issues);
    }
}
