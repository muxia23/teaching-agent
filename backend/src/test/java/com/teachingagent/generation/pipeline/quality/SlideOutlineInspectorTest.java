package com.teachingagent.generation.pipeline.quality;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SlideOutlineInspectorTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final SlideOutlineInspector inspector = new SlideOutlineInspector();

    private JsonNode outline(String... layouts) {
        var root = mapper.createObjectNode();
        var slides = root.putArray("slides");
        for (String layout : layouts) {
            slides.addObject().put("layout", layout).put("title", "T").putArray("points").add("p");
        }
        return root;
    }

    @Test
    void passesValidOutline() {
        assertThat(inspector.inspect(outline("cover", "content", "closing"), null).isPassed()).isTrue();
    }

    @Test
    void rejectsUnknownLayoutMissingTitleAndTooManyPoints() {
        var root = (com.fasterxml.jackson.databind.node.ObjectNode) outline("hero", "content");
        ((com.fasterxml.jackson.databind.node.ObjectNode) root.path("slides").get(1)).put("title", "");
        var points = ((com.fasterxml.jackson.databind.node.ObjectNode) root.path("slides").get(1)).putArray("points");
        for (int i = 0; i < 7; i++) {
            points.add("p" + i);
        }
        var report = inspector.inspect(root, null);
        assertThat(report.isPassed()).isFalse();
        assertThat(report.getIssues()).hasSize(3);
    }

    @Test
    void enforcesPageCountTolerance() throws Exception {
        var options = mapper.readTree("{\"pageCount\":10}");
        assertThat(inspector.inspect(outline("cover", "content", "content", "content", "content", "content", "content", "content", "closing"), options).isPassed()).isTrue();
        assertThat(inspector.inspect(outline("cover", "content", "closing"), options).isPassed()).isFalse();
    }

    @Test
    void allowsOneSlideEitherWayForShortDecks() throws Exception {
        var options = mapper.readTree("{\"pageCount\":4}");
        assertThat(inspector.inspect(outline("cover", "content", "content", "content", "closing"), options).isPassed()).isTrue();
        assertThat(inspector.inspect(outline("cover", "content", "closing"), options).isPassed()).isTrue();
        assertThat(inspector.inspect(outline("cover", "content", "content", "content", "content", "closing"), options).isPassed()).isFalse();
    }

    @Test
    void requiresToggledLayouts() throws Exception {
        var options = mapper.readTree("{\"includeAgenda\":true,\"includeExercises\":true,\"includeCover\":false}");
        var report = inspector.inspect(outline("cover", "content", "closing"), options);
        assertThat(report.getIssues()).anyMatch(i -> i.contains("includeAgenda"))
                .anyMatch(i -> i.contains("includeExercises"))
                .noneMatch(i -> i.contains("includeCover"));
    }

    @Test
    void rejectsEmptyOutline() {
        assertThat(inspector.inspect(mapper.createObjectNode(), null).isPassed()).isFalse();
    }

    private JsonNode expanded(int... keyPoints) {
        var root = mapper.createObjectNode();
        var slides = root.putArray("slides");
        for (int keyPoint : keyPoints) {
            slides.addObject().put("layout", keyPoint == 1 ? "cover" : keyPoint == 3 ? "closing" : "content")
                    .put("title", "T").put("keyPoint", keyPoint).putArray("points").add("p");
        }
        return root;
    }

    @Test
    void acceptsKeyPointsSplitIntoSeveralSlidesInOrder() {
        var keyPoints = outline("cover", "content", "closing");
        assertThat(inspector.inspectExpansion(expanded(1, 2, 2, 2, 2, 3), null, keyPoints).isPassed()).isTrue();
    }

    @Test
    void rejectsMissingReorderedUnknownAndSplitCoverKeyPoints() {
        var keyPoints = outline("cover", "content", "closing");
        assertThat(inspector.inspectExpansion(expanded(1, 2, 2), null, keyPoints).getIssues())
                .anyMatch(issue -> issue.contains("key point 3") && issue.contains("no slide"));
        assertThat(inspector.inspectExpansion(expanded(1, 3, 2, 3), null, keyPoints).getIssues())
                .anyMatch(issue -> issue.contains("keep the teacher's order"));
        assertThat(inspector.inspectExpansion(expanded(1, 2, 4, 3), null, keyPoints).getIssues())
                .anyMatch(issue -> issue.contains("keyPoint must be 1..3"));
        assertThat(inspector.inspectExpansion(expanded(1, 1, 2, 3), null, keyPoints).getIssues())
                .anyMatch(issue -> issue.contains("must stay one slide"));
    }
}
