package com.teachingagent.generation.pipeline.quality;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GenerationMetricsTest {

    private SimpleMeterRegistry registry;
    private GenerationMetrics metrics;

    @BeforeEach
    void setUp() {
        registry = new SimpleMeterRegistry();
        metrics = new GenerationMetrics(registry);
    }

    @Test
    void shouldRecordInspectFailure() {
        metrics.recordInspectFailure("slide-outline-json");
        assertThat(registry.counter("ai.generation.inspect.failure", "contentType", "slide-outline-json").count()).isEqualTo(1.0);
    }

    @Test
    void shouldRecordRefinementLifecycle() {
        metrics.recordRefinementAttempt("game-spec-json");
        metrics.recordRefinementSuccess("game-spec-json");
        metrics.recordRefinementFailure("animation-spec-json");

        assertThat(registry.counter("ai.generation.refinement.attempt", "contentType", "game-spec-json").count()).isEqualTo(1.0);
        assertThat(registry.counter("ai.generation.refinement.success", "contentType", "game-spec-json").count()).isEqualTo(1.0);
        assertThat(registry.counter("ai.generation.refinement.failure", "contentType", "animation-spec-json").count()).isEqualTo(1.0);
    }

    @Test
    void shouldRecordRefinementDuration() {
        io.micrometer.core.instrument.Timer.Sample sample = metrics.startTimer();
        metrics.recordRefinementDuration(sample, "courseware-markdown");
        assertThat(registry.timer("ai.generation.refinement.duration", "contentType", "courseware-markdown").count()).isEqualTo(1L);
    }

    @Test
    void shouldNormalizeTag() {
        metrics.recordInspectFailure("Game.Spec-JSON!?");
        assertThat(registry.counter("ai.generation.inspect.failure", "contentType", "game_spec-json__").count()).isEqualTo(1.0);
    }
}
