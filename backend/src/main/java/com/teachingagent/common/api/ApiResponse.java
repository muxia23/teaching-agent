package com.teachingagent.common.api;

public record ApiResponse<T>(int code, String message, String traceId, T data) {

    public static <T> ApiResponse<T> success(String traceId, T data) {
        return new ApiResponse<>(0, "success", traceId, data);
    }
}
