package com.teachingagent.generation.pipeline.quality;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.stereotype.Component;

import java.util.Map;

@ConditionalOnBean(AiRefinementEditor.class)
@Component
public class CircuitBreakerRefinementEditor implements RefinementEditor {

    private static final Logger log = LoggerFactory.getLogger(CircuitBreakerRefinementEditor.class);

    private final RefinementEditor delegate;
    private final RefinementCircuitBreaker circuitBreaker;

    public CircuitBreakerRefinementEditor(AiRefinementEditor delegate, RefinementCircuitBreaker circuitBreaker) {
        this.delegate = delegate;
        this.circuitBreaker = circuitBreaker;
    }

    @Override
    public String refine(String contentType, String originalOutput, QualityReport report) {
        return refine(contentType, originalOutput, report, Map.of());
    }

    @Override
    public String refine(String contentType, String originalOutput, QualityReport report, Map<String, String> contextHints) {
        if (!circuitBreaker.allowRequest()) {
            log.warn("Refinement circuit breaker is OPEN, skipping refinement for contentType={}", contentType);
            throw new RefinementSkippedException("Refinement circuit breaker is OPEN");
        }
        try {
            String result = delegate.refine(contentType, originalOutput, report, contextHints);
            circuitBreaker.recordSuccess();
            return result;
        } catch (Exception ex) {
            circuitBreaker.recordFailure();
            throw ex;
        }
    }
}
