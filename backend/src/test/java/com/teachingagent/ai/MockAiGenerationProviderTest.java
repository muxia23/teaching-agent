package com.teachingagent.ai;

import com.teachingagent.ai.dto.AiAnimationGenerateRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.ai.dto.AiCoursewareGenerateRequest;
import com.teachingagent.ai.dto.AiGenerationSummary;
import com.teachingagent.ai.dto.AiGameGenerateRequest;
import com.teachingagent.ai.dto.AiProjectSummary;
import com.teachingagent.ai.dto.AiStyleRequirements;
import com.teachingagent.ai.dto.AiUnderstandingRequest;
import com.teachingagent.ai.provider.MockAiGenerationProvider;
import com.teachingagent.generation.dto.GenerationSelectionSummary;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MockAiGenerationProviderTest {

    private final MockAiGenerationProvider provider = new MockAiGenerationProvider(new ObjectMapper());

    @Test
    void shouldUnderstandRawInstructionIntoStructuredParams() {
        var response = provider.understand(new AiUnderstandingRequest("帮我生成一个关于荷塘月色的PPT，学科是语文，七年级"));

        assertThat(response.success()).isTrue();
        assertThat(response.structuredParams().path("intent").asText()).isEqualTo("GENERATE_COURSEWARE");
        assertThat(response.structuredParams().path("topic").asText()).isEqualTo("荷塘月色");
        assertThat(response.structuredParams().path("subject").asText()).isEqualTo("语文");
        assertThat(response.structuredParams().path("gradeLevel").asText()).isEqualTo("七年级");
    }

    @Test
    void shouldUnderstandEnglishLessonLabels() {
        var response = provider.understand(new AiUnderstandingRequest(
                "Subject: Algorithms. Topic: Hash tables. Level: Year 2. Duration: 40 minutes. Goal: compare chaining and open addressing. Make slides."
        ));

        assertThat(response.structuredParams().path("subject").asText()).isEqualTo("Algorithms");
        assertThat(response.structuredParams().path("topic").asText()).isEqualTo("Hash tables");
        assertThat(response.structuredParams().path("gradeLevel").asText()).isEqualTo("Year 2");
        assertThat(response.structuredParams().path("durationMinutes").asInt()).isEqualTo(40);
        assertThat(response.structuredParams().path("goals").asText()).contains("compare chaining");
        assertThat(response.structuredParams().path("intent").asText()).isEqualTo("GENERATE_COURSEWARE");
    }

    @Test
    void shouldKeepTopicFromAnEarlierTurn() {
        var response = provider.understand(new AiUnderstandingRequest(
                "Duration: 55 minutes.",
                List.of("Topic: Dijkstra shortest paths."),
                null
        ));

        assertThat(response.structuredParams().path("topic").asText()).isEqualTo("Dijkstra shortest paths");
        assertThat(response.structuredParams().path("durationMinutes").asInt()).isEqualTo(55);
    }

    @Test
    void shouldReturnSlideOutlineHonouringRenderOptions() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        var response = provider.generateSlideOutline(new AiCoursewareGenerateRequest(
                project(),
                generation("COURSEWARE"),
                null,
                mapper.readTree("{\"pageCount\":10,\"includeAgenda\":true,\"includeSummary\":true}"),
                List.of(),
                List.of(),
                List.of(),
                style("SLIDE_DECK_JSON")
        ));

        assertThat(response.success()).isTrue();
        var slides = response.outline().path("slides");
        assertThat(slides.size()).isEqualTo(10);
        assertThat(slides.get(0).path("layout").asText()).isEqualTo("cover");
        assertThat(slides.get(slides.size() - 1).path("layout").asText()).isEqualTo("closing");
        var report = new com.teachingagent.generation.pipeline.quality.SlideOutlineInspector()
                .inspect(response.outline(), mapper.readTree("{\"pageCount\":10,\"includeAgenda\":true,\"includeSummary\":true,\"includeExercises\":true}"));
        assertThat(report.isPassed()).as(report.getIssues().toString()).isTrue();
    }

    @Test
    void shouldReturnSlotContentForEachOutlineLayout() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        for (String layout : List.of("cover", "agenda", "section", "content", "two_column", "diagram", "exercise", "summary", "closing")) {
            var outlineSlide = mapper.readTree("{\"index\":3,\"layout\":\"" + layout + "\",\"title\":\"Title\",\"points\":[\"one\",\"two\",\"three\"],\"notes\":\"n\"}");
            var response = provider.generateSlideContent(new com.teachingagent.ai.dto.AiSlideContentRequest(
                    null, "Deck", outlineSlide, 9, null, null, null));
            assertThat(response.success()).isTrue();
            assertThat(response.slide().path("layout").asText()).isEqualTo(layout);
            assertThat(response.slide().path("slots").size()).as(layout).isPositive();
        }
    }

    @Test
    void shouldReturnRenderableGameSpec() {
        var response = provider.generateGame(new AiGameGenerateRequest(
                project(),
                generation("GAME"),
                null,
                null,
                List.of(),
                List.of(),
                List.of(),
                style("GAME_SPEC_JSON")
        ));

        assertThat(response.success()).isTrue();
        assertThat(response.gameSpec()).isNotNull();
        assertThat(response.gameSpec().path("gameType").asText()).isEqualTo("SINGLE_CHOICE");
        assertThat(response.gameSpec().path("items").isArray()).isTrue();
    }

    @Test
    void shouldReturnRenderableAnimationSpec() {
        var response = provider.generateAnimation(new AiAnimationGenerateRequest(
                project(),
                generation("ANIMATION"),
                null,
                null,
                List.of(),
                List.of(),
                List.of(),
                style("ANIMATION_SPEC_JSON")
        ));

        assertThat(response.success()).isTrue();
        assertThat(response.animationSpec()).isNotNull();
        assertThat(response.animationSpec().path("animationType").asText()).isEqualTo("ENTRANCE");
        assertThat(response.animationSpec().path("elements").isArray()).isTrue();
    }

    private AiProjectSummary project() {
        return new AiProjectSummary("proj_1", "古诗词导学", "语文", "七年级", "上学期", "古诗三首", "描述", List.of("语文"));
    }

    private AiGenerationSummary generation(String outputType) {
        return new AiGenerationSummary(
                "gj_1",
                outputType,
                outputType,
                "古诗词导学",
                "PENDING",
                "usr_1",
                new GenerationSelectionSummary(List.of(), List.of(), List.of(), List.of(), false, true, false, null, 0, 0, 0, 0, List.of(), "UPLOAD", "DB")
        );
    }

    private AiStyleRequirements style(String format) {
        return new AiStyleRequirements(format, "zh-CN", "七年级", "teaching", "short", null);
    }
}
