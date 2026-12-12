package com.teachingagent.common.exception;

import com.teachingagent.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

import java.util.concurrent.ExecutionException;

import static org.assertj.core.api.Assertions.assertThat;

class ServiceUnreachableExceptionTest {

    @Test
    void shouldTreatTransportFailuresAnywhereInTheChainAsUnreachable() {
        assertThat(ServiceUnreachableException.isCause(new ServiceUnreachableException("down"))).isTrue();
        assertThat(ServiceUnreachableException.isCause(
                new ExecutionException(new ResourceAccessException("handshake failed")))).isTrue();
        assertThat(ServiceUnreachableException.isCause(
                new AppException(ErrorCode.SERVICE_UNAVAILABLE, "slide 3 failed the layout check"))).isFalse();
    }

    @Test
    void shouldRecogniseProviderCodesForServiceFailures() {
        assertThat(ServiceUnreachableException.isServiceErrorCode("AI_REMOTE_TIMEOUT")).isTrue();
        assertThat(ServiceUnreachableException.isServiceErrorCode("AI_OPENAI_COMPAT_UNREACHABLE")).isTrue();
        assertThat(ServiceUnreachableException.isServiceErrorCode("AI_OPENAI_COMPAT_UPSTREAM_ERROR")).isTrue();
        assertThat(ServiceUnreachableException.isServiceErrorCode("AI_OPENAI_COMPAT_INVALID_RESPONSE")).isFalse();
        assertThat(ServiceUnreachableException.isServiceErrorCode(null)).isFalse();
    }
}
