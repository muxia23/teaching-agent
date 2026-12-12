package com.teachingagent.common.exception;

import com.teachingagent.common.api.FieldError;
import com.teachingagent.common.error.ErrorCode;

import java.util.List;

public class AppException extends RuntimeException {
    private final ErrorCode errorCode;
    private final List<FieldError> errors;
    private final String suggestion;

    public AppException(ErrorCode errorCode) {
        this(errorCode, errorCode.defaultMessage(), List.of(), null);
    }

    public AppException(ErrorCode errorCode, String message) {
        this(errorCode, message, List.of(), null);
    }

    public AppException(ErrorCode errorCode, String message, List<FieldError> errors, String suggestion) {
        super(message);
        this.errorCode = errorCode;
        this.errors = errors;
        this.suggestion = suggestion;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public List<FieldError> getErrors() {
        return errors;
    }

    public String getSuggestion() {
        return suggestion;
    }
}
