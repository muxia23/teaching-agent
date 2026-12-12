package com.teachingagent.common.exception;

import com.teachingagent.common.api.ErrorResponse;
import com.teachingagent.common.api.FieldError;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.trace.TraceIdContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(AppException.class)
    public ResponseEntity<ErrorResponse> handleAppException(AppException ex, HttpServletRequest request) {
        ErrorCode errorCode = ex.getErrorCode();
        return build(errorCode.httpStatus(), errorCode, ex.getMessage(), request.getRequestURI(), ex.getErrors(), ex.getSuggestion());
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, BindException.class, ConstraintViolationException.class})
    public ResponseEntity<ErrorResponse> handleValidationException(Exception ex, HttpServletRequest request) {
        List<FieldError> fieldErrors = new ArrayList<>();
        if (ex instanceof MethodArgumentNotValidException manv) {
            manv.getBindingResult().getFieldErrors().forEach(fe -> fieldErrors.add(
                    new FieldError(fe.getField(), "body", fe.getDefaultMessage(), fe.getRejectedValue(), fe.getCode())));
        }
        if (ex instanceof BindException be) {
            be.getBindingResult().getFieldErrors().forEach(fe -> fieldErrors.add(
                    new FieldError(fe.getField(), "query", fe.getDefaultMessage(), fe.getRejectedValue(), fe.getCode())));
        }
        if (ex instanceof ConstraintViolationException cve) {
            cve.getConstraintViolations().forEach(v -> fieldErrors.add(
                    new FieldError(v.getPropertyPath().toString(), "query", v.getMessage(), v.getInvalidValue(), "ConstraintViolation")));
        }
        return build(HttpStatus.UNPROCESSABLE_ENTITY, ErrorCode.VALIDATION_ERROR, ErrorCode.VALIDATION_ERROR.defaultMessage(),
                request.getRequestURI(), fieldErrors, null);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleUploadTooLarge(MaxUploadSizeExceededException ex, HttpServletRequest request) {
        return build(HttpStatus.PAYLOAD_TOO_LARGE, ErrorCode.PAYLOAD_TOO_LARGE, "Choose a file up to 100 MB.",
                request.getRequestURI(), List.of(), null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleException(Exception ex, HttpServletRequest request) {
        return build(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR, ex.getMessage(), request.getRequestURI(), List.of(), null);
    }

    private ResponseEntity<ErrorResponse> build(HttpStatus status,
                                                ErrorCode errorCode,
                                                String message,
                                                String path,
                                                List<FieldError> errors,
                                                String suggestion) {
        ErrorResponse body = new ErrorResponse(
                errorCode.code(),
                message,
                TraceIdContext.get(),
                status.value(),
                errorCode.errorType(),
                path,
                OffsetDateTime.now(),
                errors,
                suggestion
        );
        return ResponseEntity.status(status).body(body);
    }
}
