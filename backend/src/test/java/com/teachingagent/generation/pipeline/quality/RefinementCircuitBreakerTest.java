package com.teachingagent.generation.pipeline.quality;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RefinementCircuitBreakerTest {

    @Test
    void shouldStartClosedAndAllowRequests() {
        RefinementCircuitBreaker cb = new RefinementCircuitBreaker(3, 60000);
        assertThat(cb.allowRequest()).isTrue();
        assertThat(cb.currentState()).isEqualTo(RefinementCircuitBreaker.State.CLOSED);
    }

    @Test
    void shouldOpenAfterThresholdFailures() {
        RefinementCircuitBreaker cb = new RefinementCircuitBreaker(2, 60000);
        cb.recordFailure();
        assertThat(cb.allowRequest()).isTrue();
        cb.recordFailure();
        assertThat(cb.currentState()).isEqualTo(RefinementCircuitBreaker.State.OPEN);
        assertThat(cb.allowRequest()).isFalse();
    }

    @Test
    void shouldHalfOpenAfterTimeout() throws InterruptedException {
        RefinementCircuitBreaker cb = new RefinementCircuitBreaker(1, 50);
        cb.recordFailure();
        assertThat(cb.allowRequest()).isFalse();
        Thread.sleep(60);
        assertThat(cb.allowRequest()).isTrue();
        assertThat(cb.currentState()).isEqualTo(RefinementCircuitBreaker.State.HALF_OPEN);
    }

    @Test
    void shouldCloseFromHalfOpenOnSuccess() throws InterruptedException {
        RefinementCircuitBreaker cb = new RefinementCircuitBreaker(1, 50);
        cb.recordFailure();
        assertThat(cb.currentState()).isEqualTo(RefinementCircuitBreaker.State.OPEN);
        Thread.sleep(60);
        assertThat(cb.allowRequest()).isTrue();
        cb.recordSuccess();
        assertThat(cb.currentState()).isEqualTo(RefinementCircuitBreaker.State.CLOSED);
        assertThat(cb.allowRequest()).isTrue();
    }

    @Test
    void shouldReOpenFromHalfOpenOnFailure() throws InterruptedException {
        RefinementCircuitBreaker cb = new RefinementCircuitBreaker(1, 50);
        cb.recordFailure();
        Thread.sleep(60);
        assertThat(cb.allowRequest()).isTrue();
        cb.recordFailure();
        assertThat(cb.currentState()).isEqualTo(RefinementCircuitBreaker.State.OPEN);
        assertThat(cb.allowRequest()).isFalse();
    }

    @Test
    void shouldResetFailureCountOnSuccess() {
        RefinementCircuitBreaker cb = new RefinementCircuitBreaker(3, 60000);
        cb.recordFailure();
        cb.recordSuccess();
        cb.recordFailure();
        cb.recordFailure();
        assertThat(cb.currentState()).isEqualTo(RefinementCircuitBreaker.State.CLOSED);
        assertThat(cb.allowRequest()).isTrue();
    }

    @Test
    void shouldUseMinimumValuesForConfiguration() {
        RefinementCircuitBreaker cb = new RefinementCircuitBreaker(0, 100);
        cb.recordFailure();
        assertThat(cb.currentState()).isEqualTo(RefinementCircuitBreaker.State.OPEN);
    }
}
