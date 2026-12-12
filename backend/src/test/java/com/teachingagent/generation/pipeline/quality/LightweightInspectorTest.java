package com.teachingagent.generation.pipeline.quality;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LightweightInspectorTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final LightweightInspector inspector = new LightweightInspector(objectMapper);

    @Test
    void shouldPassValidGameSpec() throws Exception {
        String json = """
                {
                  "gameType": "SINGLE_CHOICE",
                  "title": "Test",
                  "items": [
                    {"id": "q1", "question": "Q1", "options": ["A", "B"], "correctAnswer": "A"}
                  ]
                }
                """;
        var report = inspector.inspectGameSpec(objectMapper.readTree(json));
        assertThat(report.isPassed()).isTrue();
    }

    @Test
    void shouldFailInvalidGameType() throws Exception {
        String json = """
                {
                  "gameType": "UNKNOWN",
                  "title": "Test",
                  "items": [
                    {"id": "q1", "question": "Q1", "options": ["A"], "correctAnswer": "A"}
                  ]
                }
                """;
        var report = inspector.inspectGameSpec(objectMapper.readTree(json));
        assertThat(report.isPassed()).isFalse();
        assertThat(report.getIssues()).anyMatch(i -> i.contains("gameType"));
    }

    @Test
    void shouldPassValidAnimationSpec() throws Exception {
        String json = """
                {
                  "animationType": "ENTRANCE",
                  "title": "Test",
                  "elements": [
                    {"id": "el1", "animation": "fadeInUp", "duration": "0.8s"}
                  ]
                }
                """;
        var report = inspector.inspectAnimationSpec(objectMapper.readTree(json));
        assertThat(report.isPassed()).isTrue();
    }

    @Test
    void shouldFailMissingElementIdOrSelector() throws Exception {
        String json = """
                {
                  "animationType": "ENTRANCE",
                  "title": "Test",
                  "elements": [
                    {"animation": "fadeIn"}
                  ]
                }
                """;
        var report = inspector.inspectAnimationSpec(objectMapper.readTree(json));
        assertThat(report.isPassed()).isFalse();
        assertThat(report.getIssues()).anyMatch(i -> i.contains("id 或 selector"));
    }

}
