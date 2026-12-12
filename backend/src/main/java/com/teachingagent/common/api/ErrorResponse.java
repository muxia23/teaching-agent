package com.teachingagent.common.api;

import java.time.OffsetDateTime;
import java.util.List;

public record ErrorResponse(
        int code,
        String message,
        String traceId,
        int status,
        String errorType,
        String path,
        OffsetDateTime timestamp,
        List<FieldError> errors,
        String suggestion
) {
}
