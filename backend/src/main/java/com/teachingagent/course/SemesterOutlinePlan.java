package com.teachingagent.course;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.generation.pipeline.quality.SlideOutlineInspector;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.StreamSupport;

@Component
class SemesterOutlinePlan {

    static final int WEEK_COUNT = 16;
    private final ObjectMapper json;
    private final SlideOutlineInspector inspector;

    SemesterOutlinePlan(ObjectMapper json, SlideOutlineInspector inspector) {
        this.json = json;
        this.inspector = inspector;
    }

    ObjectNode goals(JsonNode plan) {
        ObjectNode result = json.createObjectNode();
        ArrayNode objectives = result.putArray("objectives");
        for (JsonNode objective : array(plan.path("objectives"), 32, "objectives")) {
            objectives.add(text(objective, 500, "objective"));
        }
        ArrayNode weeks = result.putArray("weeks");
        Set<Integer> seen = new HashSet<>();
        for (JsonNode item : array(plan.path("weeks"), WEEK_COUNT, "weeks")) {
            int week = week(item, seen);
            weeks.addObject().put("week", week).put("topic", text(item.path("topic"), 160, "week " + week + " topic"));
        }
        return result;
    }

    List<SemesterCourseMapper.Week> weeks(String courseId, JsonNode plan, JsonNode goals) {
        ArrayNode weeks = array(plan.path("weeks"), WEEK_COUNT, "weeks");
        if (weeks.size() != WEEK_COUNT) {
            throw invalid("Expected an outline for each of the " + WEEK_COUNT + " weeks.");
        }
        Set<Integer> seen = new HashSet<>();
        return StreamSupport.stream(weeks.spliterator(), false).map(item -> {
            int week = week(item, seen);
            String topic = assignedTopic(goals, week);
            if (topic == null) {
                topic = text(item.path("topic"), 160, "week " + week + " topic");
            }
            try {
                return new SemesterCourseMapper.Week(courseId, week, topic,
                        outline(item.path("outline")).toString(), 1, null);
            } catch (AppException ex) {
                throw invalid("Week " + week + ": " + ex.getMessage());
            }
        }).toList();
    }

    /**
     * The usable weeks of a possibly incomplete answer: each week is checked on its own, and weeks that
     * are invalid, repeated or not asked for are skipped instead of failing the rest.
     */
    java.util.Map<Integer, SemesterCourseMapper.Week> usableWeeks(String courseId, JsonNode plan, JsonNode goals,
                                                                  java.util.Collection<Integer> wanted) {
        java.util.Map<Integer, SemesterCourseMapper.Week> result = new java.util.TreeMap<>();
        JsonNode weeks = plan == null ? null : plan.path("weeks");
        if (weeks == null || !weeks.isArray()) {
            return result;
        }
        for (JsonNode item : weeks) {
            JsonNode value = item.path("week");
            int week = value.canConvertToInt() ? value.asInt() : -1;
            if (!value.isIntegralNumber() || !wanted.contains(week) || result.containsKey(week)) {
                continue;
            }
            try {
                String topic = assignedTopic(goals, week);
                if (topic == null) {
                    topic = text(item.path("topic"), 160, "week " + week + " topic");
                }
                result.put(week, new SemesterCourseMapper.Week(courseId, week, topic,
                        outline(item.path("outline")).toString(), 1, null));
            } catch (AppException ex) {
                // this week is redrafted on its own
            }
        }
        return result;
    }

    ObjectNode outline(JsonNode input) {
        if (!input.isObject()) {
            throw invalid("A lesson outline is required.");
        }
        ObjectNode result = json.createObjectNode();
        result.put("deckTitle", text(input.path("deckTitle"), 160, "deck title"));
        result.put("language", "en");
        ArrayNode slides = result.putArray("slides");
        for (JsonNode item : array(input.path("slides"), 30, "slides")) {
            int index = slides.size() + 1;
            String layout = text(item.path("layout"), 24, "slide " + index + " layout");
            int titleLimit = switch (layout) {
                case "cover", "closing" -> 36;
                case "section" -> 44;
                default -> 60;
            };
            ObjectNode slide = slides.addObject()
                    .put("index", index)
                    .put("layout", layout)
                    .put("title", text(item.path("title"), titleLimit, "slide " + index + " title"));
            ArrayNode points = slide.putArray("points");
            for (JsonNode point : array(item.path("points"), 6, "slide " + index + " points")) {
                points.add(text(point, 250, "slide " + index + " point"));
            }
            if (item.hasNonNull("notes") && !item.path("notes").asText("").isBlank()) {
                slide.put("notes", text(item.path("notes"), 1000, "slide " + index + " notes"));
            }
        }
        var report = inspector.inspect(result, null);
        if (!report.isPassed()) {
            throw invalid(String.join("; ", report.getIssues()));
        }
        return result;
    }

    private String assignedTopic(JsonNode goals, int week) {
        for (JsonNode item : goals.path("weeks")) {
            if (item.path("week").asInt() == week) {
                return item.path("topic").asText();
            }
        }
        return null;
    }

    private int week(JsonNode item, Set<Integer> seen) {
        JsonNode value = item.path("week");
        int week = value.asInt(-1);
        if (!value.isIntegralNumber() || !value.canConvertToInt() || week < 1 || week > WEEK_COUNT || !seen.add(week)) {
            throw invalid("Each week must have a distinct number from 1 to " + WEEK_COUNT + ".");
        }
        return week;
    }

    private ArrayNode array(JsonNode value, int max, String field) {
        if (!(value instanceof ArrayNode array) || array.size() > max) {
            throw invalid("Expected a list of up to " + max + " for " + field + ".");
        }
        return array;
    }

    private String text(JsonNode value, int max, String field) {
        String text = value.asText("").strip();
        if (!value.isTextual() || text.isEmpty() || text.length() > max) {
            throw invalid("Enter " + field + " using 1 to " + max + " characters.");
        }
        return text;
    }

    private AppException invalid(String message) {
        return new AppException(ErrorCode.VALIDATION_ERROR, message);
    }
}
