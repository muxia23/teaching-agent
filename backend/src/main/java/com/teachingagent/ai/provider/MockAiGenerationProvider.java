package com.teachingagent.ai.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.teachingagent.ai.dto.AiAnimationGenerateRequest;
import com.teachingagent.ai.dto.AiAnimationGenerateResponse;
import com.teachingagent.ai.dto.AiCoursewareGenerateRequest;
import com.teachingagent.ai.dto.AiSlideContentRequest;
import com.teachingagent.ai.dto.AiSlideContentResponse;
import com.teachingagent.ai.dto.AiSlideOutlineResponse;
import com.teachingagent.ai.dto.AiFragmentSummary;
import com.teachingagent.ai.dto.AiGameGenerateRequest;
import com.teachingagent.ai.dto.AiGameGenerateResponse;
import com.teachingagent.ai.dto.AiSemesterPlanRequest;
import com.teachingagent.ai.dto.AiSemesterPlanResponse;
import com.teachingagent.ai.dto.AiUnderstandingRequest;
import com.teachingagent.ai.dto.AiUnderstandingResult;
import com.teachingagent.ai.dto.AiTranscriptSegmentSummary;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
@ConditionalOnProperty(prefix = "app.providers", name = "ai", havingValue = "mock", matchIfMissing = true)
public class MockAiGenerationProvider implements AiGenerationProvider {

    private static final Pattern TOPIC_PATTERN = Pattern.compile("关于\\s*(.+?)\\s*(?:的)?(?:PPT|课件|教案|互动|游戏)");
    private static final Pattern SUBJECT_PATTERN = Pattern.compile("(语文|数学|英语|物理|化学|生物|历史|地理|政治|道德与法治|科学|音乐|美术|信息技术)");
    private static final Pattern GRADE_PATTERN = Pattern.compile("(一年级|二年级|三年级|四年级|五年级|六年级|七年级|八年级|九年级|高一|高二|高三|[1-9]年级)");
    private static final Pattern SUBJECT_EN_PATTERN = Pattern.compile("(?i)(?:subject|course)\\s*[:：]\\s*([^\\n.;]+)");
    private static final Pattern TOPIC_EN_PATTERN = Pattern.compile("(?i)(?:lesson title|topic|title)\\s*[:：]\\s*([^\\n.;]+)");
    private static final Pattern LEVEL_EN_PATTERN = Pattern.compile("(?i)(?:level|year|grade)\\s*[:：]\\s*([^\\n.;]+)");
    private static final Pattern DURATION_EN_PATTERN = Pattern.compile("(?i)(?:duration|length)\\s*[:：]?\\s*(\\d+)");
    private static final Pattern GOAL_EN_PATTERN = Pattern.compile("(?i)(?:goals?|objectives?)\\s*[:：]\\s*([^\\n.;]+)");

    private final ObjectMapper objectMapper;

    public MockAiGenerationProvider(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public AiUnderstandingResult understand(AiUnderstandingRequest request) {
        String instruction = request == null ? null : request.instruction();
        ObjectNode structuredParams = objectMapper.createObjectNode();
        structuredParams.put("intent", detectIntent(instruction));
        structuredParams.put("targetType", detectTargetType(instruction));
        structuredParams.put("rawInstruction", safe(instruction));
        putIfNotBlank(structuredParams, "topic", firstNonBlank(matchField(request, TOPIC_PATTERN), matchField(request, TOPIC_EN_PATTERN)));
        putIfNotBlank(structuredParams, "subject", firstNonBlank(matchField(request, SUBJECT_PATTERN), matchField(request, SUBJECT_EN_PATTERN)));
        putIfNotBlank(structuredParams, "gradeLevel", firstNonBlank(matchField(request, GRADE_PATTERN), matchField(request, LEVEL_EN_PATTERN)));
        putIfNotBlank(structuredParams, "goals", matchField(request, GOAL_EN_PATTERN));
        String durationText = matchField(request, DURATION_EN_PATTERN);
        if (durationText != null && !durationText.isBlank()) {
            structuredParams.put("durationMinutes", Integer.parseInt(durationText.trim()));
        }
        return new AiUnderstandingResult(
                true,
                structuredParams,
                "mock-ai-generated understanding result",
                List.of("mock provider used"),
                null,
                null
        );
    }

    @Override
    public AiSlideOutlineResponse generateSlideOutline(AiCoursewareGenerateRequest request) {
        JsonNode profile = request.contentProfile();
        if (profile != null && profile.path("lessonOutline").path("slides").isArray()) {
            return expandKeyPoints(profile.path("lessonOutline"), request.renderOptions());
        }
        String title = lessonTitle(profile, request.generation() == null ? null : request.generation().title(), "Slides");
        String subject = firstNonBlank(profileText(profile, "subject"), request.project() == null ? "" : request.project().subject(), "Not set");
        String level = firstNonBlank(profileText(profile, "gradeLevel"), request.project() == null ? "" : request.project().gradeLevel(), "Not set");
        List<String> goals = profileLines(profile, "teachingObjectives");
        if (goals.isEmpty()) {
            goals = List.of("Explain " + title + " with one worked example.");
        }
        List<String> highlights = collectHighlights(request.selectedFragments(), request.selectedTranscriptSegments());
        List<String> sources = highlights.isEmpty() ? List.of("Use the worked example from the materials.") : highlights;

        ObjectNode outline = objectMapper.createObjectNode();
        outline.put("deckTitle", shortText(title, 60));
        outline.put("language", "en");
        ArrayNode slides = outline.putArray("slides");
        JsonNode options = request.renderOptions();
        boolean agenda = options != null && options.path("includeAgenda").asBoolean(false);
        boolean summary = options != null && options.path("includeSummary").asBoolean(false);
        int pageCount = options == null ? 0 : options.path("pageCount").asInt(0);
        int fixed = 5 + (agenda ? 1 : 0) + (summary ? 1 : 0);
        int extra = Math.max(0, Math.min(pageCount, 30) - fixed);
        int index = 1;
        addOutlineSlide(slides, index++, "cover", title, List.of(subject + " · " + level), "Introduce the topic.");
        if (agenda) {
            addOutlineSlide(slides, index++, "agenda", "Today's Lecture",
                    List.of("Learning goals", "From the materials", "Practice", "Wrap-up"), "Preview the lecture.");
        }
        addOutlineSlide(slides, index++, "content", "Learning Goals", goals, "State what students will be able to do.");
        addOutlineSlide(slides, index++, "two_column", "From the Materials", sources, "Walk through the source passages.");
        for (int i = 0; i < extra; i++) {
            String point = sources.get(i % sources.size());
            addOutlineSlide(slides, index++, "content", "Key Idea " + (i + 1), List.of(point), "Explain this idea with an example.");
        }
        addOutlineSlide(slides, index++, "exercise", "Try It Yourself",
                List.of("Apply " + shortText(title, 40) + " to the example from class and explain each step."),
                "Give students five minutes.");
        if (summary) {
            addOutlineSlide(slides, index++, "summary", "Summary", goals, "Recap the goals.");
        }
        addOutlineSlide(slides, index, "closing", "Questions?", List.of("Next: the follow-up example"), "Wrap up.");
        return new AiSlideOutlineResponse(true, outline, "mock-ai-generated slide outline", List.of("mock provider used"), null, null);
    }

    @Override
    public AiSemesterPlanResponse generateSemesterPlan(AiSemesterPlanRequest request) {
        ObjectNode plan = objectMapper.createObjectNode();
        ArrayNode weeks = plan.putArray("weeks");
        if (request.confirmedGoals() == null) {
            ArrayNode objectives = plan.putArray("objectives");
            Pattern weekLine = Pattern.compile("(?i)^week\\s+(\\d{1,2})\\s*[:.\\-]\\s*(.+)$");
            for (String line : request.sourceText().lines().map(String::strip).filter(s -> !s.isEmpty()).toList()) {
                Matcher match = weekLine.matcher(line);
                if (match.matches()) {
                    int week = Integer.parseInt(match.group(1));
                    if (week >= 1 && week <= request.weekCount()
                            && weeks.findValues("week").stream().noneMatch(value -> value.asInt() == week)) {
                        weeks.addObject().put("week", week).put("topic", shortText(match.group(2), 160));
                    }
                } else if (objectives.size() < 12) {
                    objectives.add(shortText(line, 250));
                }
            }
        } else {
            List<Integer> wanted = request.onlyWeeks() != null ? request.onlyWeeks()
                    : java.util.stream.IntStream.rangeClosed(1, request.weekCount()).boxed().toList();
            for (int week : wanted) {
                String topic = request.courseName() + " · Week " + week;
                for (JsonNode assigned : request.confirmedGoals().path("weeks")) {
                    if (assigned.path("week").asInt() == week) {
                        topic = assigned.path("topic").asText();
                        break;
                    }
                }
                ObjectNode profile = objectMapper.createObjectNode().put("lessonTitle", shortText(topic, 36));
                ObjectNode options = objectMapper.createObjectNode().put("pageCount", 5);
                JsonNode outline = generateSlideOutline(new AiCoursewareGenerateRequest(
                        null, null, profile, options, List.of(), List.of(), List.of(), null)).outline();
                weeks.addObject().put("week", week).put("topic", shortText(topic, 160)).set("outline", outline);
            }
        }
        return new AiSemesterPlanResponse(true, plan, List.of("mock provider used"), null, null);
    }

    @Override
    public AiSlideContentResponse generateSlideContent(AiSlideContentRequest request) {
        JsonNode outlineSlide = request.outlineSlide();
        String layout = outlineSlide.path("layout").asText("content");
        List<String> points = new ArrayList<>();
        outlineSlide.path("points").forEach(point -> points.add(shortText(point.asText(""), 90)));
        ObjectNode slide = objectMapper.createObjectNode();
        slide.put("index", outlineSlide.path("index").asInt(1));
        slide.put("layout", layout);
        slide.put("title", shortText(outlineSlide.path("title").asText("Slide"), 48));
        ObjectNode slots = slide.putObject("slots");
        String first = points.isEmpty() ? "" : points.get(0);
        switch (layout) {
            case "cover", "closing" -> slots.put("subtitle", first);
            case "section" -> {
                slots.put("number", "%02d".formatted(outlineSlide.path("index").asInt(1)));
                slots.put("description", first);
            }
            case "agenda" -> putBullets(slots, "items", points);
            case "two_column" -> {
                int half = (Math.min(points.size(), 6) + 1) / 2;
                putBullets(slots, "left", points.subList(0, Math.min(half, points.size())));
                putBullets(slots, "right", points.size() > half ? points.subList(half, Math.min(points.size(), 6)) : List.of("Discuss with a partner."));
            }
            case "diagram" -> {
                ObjectNode diagram = slots.putObject("diagram");
                ObjectNode svg = diagram.putArray("blocks").addObject();
                svg.put("type", "svg");
                svg.put("svg", "<rect x=\"230\" y=\"190\" width=\"300\" height=\"120\" rx=\"16\" fill=\"#6F9BCC\"/>"
                        + "<text x=\"380\" y=\"260\" fill=\"#FFFFFF\" font-size=\"28\" text-anchor=\"middle\">Concept</text>");
                slots.put("caption", first);
            }
            default -> putBullets(slots, "body", points.subList(0, Math.min(points.size(), 5)));
        }
        slide.put("notes", outlineSlide.path("notes").asText(""));
        return new AiSlideContentResponse(true, slide, List.of("mock provider used"), null, null);
    }

    /** Splits the teacher's key points into pageCount slides: one-slide layouts stay single, others share the rest. */
    private AiSlideOutlineResponse expandKeyPoints(JsonNode keyPoints, JsonNode options) {
        JsonNode items = keyPoints.path("slides");
        int target = Math.max(items.size(), options == null ? items.size() : options.path("pageCount").asInt(items.size()));
        List<Integer> teaching = new ArrayList<>();
        int[] pages = new int[items.size()];
        for (int i = 0; i < items.size(); i++) {
            pages[i] = 1;
            if (!List.of("cover", "agenda", "summary", "closing").contains(items.get(i).path("layout").asText())) {
                teaching.add(i);
            }
        }
        for (int extra = target - items.size(), i = 0; extra > 0 && !teaching.isEmpty(); extra--, i++) {
            pages[teaching.get(i % teaching.size())]++;
        }
        ObjectNode outline = objectMapper.createObjectNode();
        outline.put("deckTitle", keyPoints.path("deckTitle").asText("Slides"));
        outline.put("language", "en");
        ArrayNode slides = outline.putArray("slides");
        int index = 1;
        for (int i = 0; i < items.size(); i++) {
            JsonNode item = items.get(i);
            List<String> points = new ArrayList<>();
            item.path("points").forEach(point -> points.add(point.asText("")));
            for (int page = 0; page < pages[i]; page++) {
                String title = page == 0 ? item.path("title").asText("Slide") : shortText(item.path("title").asText("Slide"), 50) + " (cont.)";
                String layout = page == 0 ? item.path("layout").asText("content") : "content";
                addOutlineSlide(slides, index++, layout, title, points.isEmpty() ? List.of("Step " + (page + 1)) : points,
                        "Explain step " + (page + 1) + ".");
                ((ObjectNode) slides.get(slides.size() - 1)).put("keyPoint", i + 1);
            }
        }
        return new AiSlideOutlineResponse(true, outline, "mock-ai-expanded key points", List.of("mock provider used"), null, null);
    }

    private void addOutlineSlide(ArrayNode slides, int index, String layout, String title, List<String> points, String notes) {
        ObjectNode slide = slides.addObject();
        slide.put("index", index);
        slide.put("layout", layout);
        slide.put("title", title);
        ArrayNode array = slide.putArray("points");
        points.stream().limit(5).forEach(point -> array.add(safe(point)));
        slide.put("notes", notes);
    }

    private void putBullets(ObjectNode slots, String slot, List<String> items) {
        ObjectNode block = slots.putObject(slot).putArray("blocks").addObject();
        block.put("type", "bullets");
        ArrayNode array = block.putArray("items");
        items.forEach(array::add);
    }

    private String shortText(String value, int max) {
        String text = safe(value).replaceAll("\\s+", " ").trim();
        return text.length() <= max ? text : text.substring(0, max - 1).trim() + "…";
    }

    @Override
    public AiGameGenerateResponse generateGame(AiGameGenerateRequest request) {
        String title = fallbackTitle(request.generation() == null ? null : request.generation().title(), "示例小游戏");
        List<String> highlights = collectHighlights(request.selectedFragments(), request.selectedTranscriptSegments());
        ArrayNode items = objectMapper.createArrayNode();
        for (int i = 0; i < Math.min(highlights.size(), 3); i++) {
            String highlight = highlights.get(i);
            ObjectNode item = items.addObject();
            item.put("id", "q" + (i + 1));
            item.put("question", "根据资料完成判断：" + trimForPrompt(highlight, 36));
            item.putArray("options")
                    .add(trimForPrompt(highlight, 20))
                    .add("与资料不符");
            item.put("correctAnswer", trimForPrompt(highlight, 20));
        }
        if (items.size() == 0) {
            ObjectNode item = items.addObject();
            item.put("id", "q1");
            item.put("question", "请选择本课的核心学习方式");
            item.putArray("options")
                    .add("结合资料片段完成互动练习")
                    .add("脱离资料随机作答");
            item.put("correctAnswer", "结合资料片段完成互动练习");
        }
        ObjectNode spec = objectMapper.createObjectNode();
        spec.put("gameType", "SINGLE_CHOICE");
        spec.put("title", title);
        spec.set("items", items);
        ObjectNode settings = spec.putObject("settings");
        settings.put("timeLimit", 120);
        settings.put("showScore", true);
        return new AiGameGenerateResponse(
                true,
                spec,
                "mock-ai-generated game spec json",
                List.of("mock provider used"),
                null,
                null
        );
    }

    @Override
    public AiAnimationGenerateResponse generateAnimation(AiAnimationGenerateRequest request) {
        String title = fallbackTitle(request.generation() == null ? null : request.generation().title(), "示例动画");
        List<String> highlights = collectHighlights(request.selectedFragments(), request.selectedTranscriptSegments());
        ArrayNode elements = objectMapper.createArrayNode();
        for (int i = 0; i < Math.min(highlights.size(), 3); i++) {
            ObjectNode element = elements.addObject();
            element.put("id", "element-" + (i + 1));
            element.put("selector", ".preview-item-" + (i + 1));
            element.put("label", trimForPrompt(highlights.get(i), 24));
            element.put("animation", i == 0 ? "fadeInUp" : "slideInLeft");
            element.put("duration", "0.8s");
            element.put("delay", i * 0.2 + "s");
            element.put("easing", "ease-out");
        }
        if (elements.size() == 0) {
            ObjectNode element = elements.addObject();
            element.put("id", "element-1");
            element.put("selector", ".preview-item-1");
            element.put("label", "课堂重点");
            element.put("animation", "fadeIn");
            element.put("duration", "0.8s");
            element.put("delay", "0s");
            element.put("easing", "ease-out");
        }
        ObjectNode spec = objectMapper.createObjectNode();
        spec.put("animationType", "ENTRANCE");
        spec.put("title", title);
        spec.set("elements", elements);
        ObjectNode settings = spec.putObject("settings");
        settings.put("loop", false);
        settings.put("autoplay", true);
        settings.put("backgroundColor", "#f5efe6");
        return new AiAnimationGenerateResponse(
                true,
                spec,
                "mock-ai-generated animation spec json",
                List.of("mock provider used"),
                null,
                null
        );
    }

    @Override
    public String provider() {
        return "mock";
    }

    private List<String> collectHighlights(List<AiFragmentSummary> fragments,
                                           List<AiTranscriptSegmentSummary> transcriptSegments) {
        List<String> highlights = new ArrayList<>();
        if (fragments != null) {
            for (AiFragmentSummary fragment : fragments) {
                if (fragment == null) {
                    continue;
                }
                String text = safe(fragment.snippet());
                if (text.isBlank()) {
                    text = safe(fragment.contentSummary());
                }
                if (text.isBlank()) {
                    text = safe(fragment.contentText());
                }
                if (!text.isBlank()) {
                    highlights.add(text);
                }
            }
        }
        if (transcriptSegments != null) {
            for (AiTranscriptSegmentSummary segment : transcriptSegments) {
                if (segment == null) {
                    continue;
                }
                String text = safe(segment.text());
                if (!text.isBlank()) {
                    highlights.add(text);
                }
            }
        }
        if (highlights.isEmpty()) {
            highlights.add("No passage was selected. Follow the lesson title, subject, and goals.");
        }
        return highlights.stream().limit(5).toList();
    }

    private void putIfNotBlank(ObjectNode node, String fieldName, String value) {
        if (value != null && !value.isBlank()) {
            node.put(fieldName, value.trim());
        }
    }

    private String detectIntent(String instruction) {
        String safeInstruction = safe(instruction);
        if (safeInstruction.contains("PPT") || safeInstruction.contains("课件") || containsIgnoreCase(safeInstruction, "slides")) {
            return "GENERATE_COURSEWARE";
        }
        if (safeInstruction.contains("互动") || safeInstruction.contains("游戏")) {
            return "GENERATE_INTERACTIVE_RESOURCE";
        }
        return "GENERAL_UNDERSTANDING";
    }

    private String detectTargetType(String instruction) {
        String safeInstruction = safe(instruction);
        if (safeInstruction.contains("PPT") || safeInstruction.contains("课件") || containsIgnoreCase(safeInstruction, "slides")) {
            return "COURSEWARE";
        }
        if (safeInstruction.contains("互动") || safeInstruction.contains("游戏")) {
            return "INTERACTIVE_RESOURCE";
        }
        return "UNKNOWN";
    }

    private boolean containsIgnoreCase(String value, String needle) {
        return value.toLowerCase(java.util.Locale.ROOT).contains(needle.toLowerCase(java.util.Locale.ROOT));
    }

    private String matchGroup(String instruction, Pattern pattern) {
        String safeInstruction = safe(instruction);
        Matcher matcher = pattern.matcher(safeInstruction);
        if (!matcher.find()) {
            return null;
        }
        return matcher.group(1);
    }

    private String matchField(AiUnderstandingRequest request, Pattern pattern) {
        if (request == null) {
            return null;
        }
        String fromInstruction = matchGroup(request.instruction(), pattern);
        if (fromInstruction != null && !fromInstruction.isBlank()) {
            return fromInstruction;
        }
        List<String> turns = request.turns();
        if (turns == null || turns.isEmpty()) {
            return null;
        }
        for (int index = turns.size() - 1; index >= 0; index--) {
            String fromTurn = matchGroup(turns.get(index), pattern);
            if (fromTurn != null && !fromTurn.isBlank()) {
                return fromTurn;
            }
        }
        return null;
    }

    private String fallbackTitle(String title, String fallback) {
        return title == null || title.isBlank() ? fallback : title.trim();
    }

    private String lessonTitle(JsonNode profile, String generationTitle, String fallback) {
        String fromProfile = profileText(profile, "lessonTitle");
        if (!fromProfile.isBlank()) {
            return fromProfile;
        }
        return fallbackTitle(generationTitle, fallback);
    }

    private String profileText(JsonNode profile, String field) {
        if (profile == null || profile.isNull() || profile.isMissingNode()) {
            return "";
        }
        JsonNode value = profile.path(field);
        if (value.isMissingNode() || value.isNull()) {
            return "";
        }
        return value.isTextual() ? value.asText("").trim() : "";
    }

    private List<String> profileLines(JsonNode profile, String field) {
        if (profile == null || profile.isNull() || profile.isMissingNode()) {
            return List.of();
        }
        JsonNode value = profile.path(field);
        if (!value.isArray()) {
            return List.of();
        }
        List<String> lines = new ArrayList<>();
        value.forEach(item -> {
            if (item != null && item.isTextual() && !item.asText().isBlank()) {
                lines.add(item.asText().trim());
            }
        });
        return lines;
    }

    private String firstNonBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return "";
    }

    private String trimForPrompt(String value, int maxLength) {
        String safe = safe(value);
        if (safe.length() <= maxLength) {
            return safe;
        }
        return safe.substring(0, maxLength);
    }

    private String slug(String value) {
        return safe(value).toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
    }

    private String safe(String value) {
        return value == null ? "" : value.trim();
    }
}
