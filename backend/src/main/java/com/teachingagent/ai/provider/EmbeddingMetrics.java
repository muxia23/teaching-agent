package com.teachingagent.ai.provider;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

@Component
public class EmbeddingMetrics {

    private final MeterRegistry meterRegistry;

    public EmbeddingMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    public void recordGenerateAttempt(int batchSize) {
        Counter.builder("embedding.generate.attempt")
                .description("Number of embedding generation attempts")
                .tag("batchSize", normalizeBatchSize(batchSize))
                .register(meterRegistry)
                .increment();
    }

    public void recordGenerateSuccess(int batchSize) {
        Counter.builder("embedding.generate.success")
                .description("Number of successful embedding generations")
                .tag("batchSize", normalizeBatchSize(batchSize))
                .register(meterRegistry)
                .increment();
    }

    public void recordGenerateFailure(String errorType) {
        Counter.builder("embedding.generate.failure")
                .description("Number of failed embedding generations")
                .tag("errorType", errorType == null ? "unknown" : errorType)
                .register(meterRegistry)
                .increment();
    }

    public Timer.Sample startTimer() {
        return Timer.start(meterRegistry);
    }

    public void recordGenerateDuration(Timer.Sample sample, int batchSize) {
        sample.stop(Timer.builder("embedding.generate.duration")
                .description("Elapsed time for embedding generation")
                .tag("batchSize", normalizeBatchSize(batchSize))
                .register(meterRegistry));
    }

    private String normalizeBatchSize(int batchSize) {
        if (batchSize <= 1) {
            return "1";
        }
        if (batchSize <= 10) {
            return "2-10";
        }
        if (batchSize <= 50) {
            return "11-50";
        }
        return "51+";
    }
}
