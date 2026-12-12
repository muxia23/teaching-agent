package com.teachingagent.common.exception;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerUploadTest {

    @Test
    void uploadOverServletLimitIs413WithReadableMessage() {
        var request = new MockHttpServletRequest("POST", "/api/v1/projects/p1/materials");
        request.setRequestURI("/api/v1/projects/p1/materials");

        var response = new GlobalExceptionHandler()
                .handleUploadTooLarge(new MaxUploadSizeExceededException(100L * 1024 * 1024), request);

        assertThat(response.getStatusCode().value()).isEqualTo(413);
        assertThat(response.getBody().code()).isEqualTo(41301);
        assertThat(response.getBody().message()).isEqualTo("Choose a file up to 100 MB.");
    }
}
