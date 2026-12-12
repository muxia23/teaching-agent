package com.teachingagent.generation.pipeline.quality;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

@Component
public class RefinementCircuitBreaker {

    private static final Logger log = LoggerFactory.getLogger(RefinementCircuitBreaker.class);

    private final int failureThreshold;
    private final Duration openDuration;

    private final AtomicInteger consecutiveFailures = new AtomicInteger(0);
    private final AtomicReference<State> state = new AtomicReference<>(State.CLOSED);
    private final AtomicReference<Instant> lastFailureTime = new AtomicReference<>();
    private final AtomicReference<Instant> openedAt = new AtomicReference<>();

    public RefinementCircuitBreaker(
            @Value("${app.ai.refinement.circuit-breaker.failure-threshold:3}") int failureThreshold,
            @Value("${app.ai.refinement.circuit-breaker.open-duration-ms:60000}") long openDurationMs) {
        this.failureThreshold = Math.max(1, failureThreshold);
        this.openDuration = Duration.ofMillis(Math.max(50, openDurationMs));
    }

    public boolean allowRequest() {
        State current = state.get();
        if (current == State.CLOSED) {
            return true;
        }
        if (current == State.OPEN) {
            Instant opened = openedAt.get();
            if (opened != null && Instant.now().isAfter(opened.plus(openDuration))) {
                if (state.compareAndSet(State.OPEN, State.HALF_OPEN)) {
                    log.warn("RefinementCircuitBreaker transitioning OPEN -> HALF_OPEN");
                }
                return true;
            }
            return false;
        }
        return true;
    }

    public void recordSuccess() {
        consecutiveFailures.set(0);
        if (state.get() == State.HALF_OPEN) {
            if (state.compareAndSet(State.HALF_OPEN, State.CLOSED)) {
                log.info("RefinementCircuitBreaker transitioning HALF_OPEN -> CLOSED");
            }
        }
    }

    public void recordFailure() {
        lastFailureTime.set(Instant.now());
        int failures = consecutiveFailures.incrementAndGet();
        if (failures >= failureThreshold && state.compareAndSet(State.CLOSED, State.OPEN)) {
            openedAt.set(Instant.now());
            log.warn("RefinementCircuitBreaker transitioning CLOSED -> OPEN after {} consecutive failures", failures);
        } else if (state.get() == State.HALF_OPEN && state.compareAndSet(State.HALF_OPEN, State.OPEN)) {
            openedAt.set(Instant.now());
            log.warn("RefinementCircuitBreaker transitioning HALF_OPEN -> OPEN");
        }
    }

    public State currentState() {
        return state.get();
    }

    public enum State {
        CLOSED, OPEN, HALF_OPEN
    }
}
