package com.teachingagent.generation.pipeline.quality;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

@Component
public class GenerationMetrics {

    private final MeterRegistry meterRegistry;

    public GenerationMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    public void recordInspectFailure(String contentType) {
        Counter.builder("ai.generation.inspect.failure")
                .description("Number of times lightweight inspector rejected generated content")
                .tag("contentType", normalizeTag(contentType))
                .register(meterRegistry)
                .increment();
    }

    public void recordRefinementAttempt(String contentType) {
        Counter.builder("ai.generation.refinement.attempt")
                .description("Number of refinement attempts")
                .tag("contentType", normalizeTag(contentType))
                .register(meterRegistry)
                .increment();
    }

    public void recordRefinementSuccess(String contentType) {
        Counter.builder("ai.generation.refinement.success")
                .description("Number of successful refinements that passed re-inspection")
                .tag("contentType", normalizeTag(contentType))
                .register(meterRegistry)
                .increment();
    }

    public void recordRefinementFailure(String contentType) {
        Counter.builder("ai.generation.refinement.failure")
                .description("Number of refinements that still failed after re-inspection")
                .tag("contentType", normalizeTag(contentType))
                .register(meterRegistry)
                .increment();
    }

    public Timer.Sample startTimer() {
        return Timer.start(meterRegistry);
    }

    public void recordRefinementDuration(Timer.Sample sample, String contentType) {
        sample.stop(Timer.builder("ai.generation.refinement.duration")
                .description("Elapsed time for a single refinement round-trip")
                .tag("contentType", normalizeTag(contentType))
                .register(meterRegistry));
    }

    private String normalizeTag(String contentType) {
        return contentType == null ? "unknown" : contentType.toLowerCase().replaceAll("[^a-z0-9_-]", "_");
    }
}
