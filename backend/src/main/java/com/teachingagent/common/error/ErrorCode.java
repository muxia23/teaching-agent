package com.teachingagent.common.error;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
    INVALID_REQUEST(40001, HttpStatus.BAD_REQUEST, "BAD_REQUEST", "请求参数错误"),
    UNAUTHORIZED(40101, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "未认证或令牌无效"),
    FORBIDDEN(40301, HttpStatus.FORBIDDEN, "FORBIDDEN", "无权限访问资源"),
    PROJECT_NOT_FOUND(40401, HttpStatus.NOT_FOUND, "NOT_FOUND", "项目不存在"),
    MATERIAL_NOT_FOUND(40402, HttpStatus.NOT_FOUND, "NOT_FOUND", "资料不存在"),
    PARSE_JOB_NOT_FOUND(40403, HttpStatus.NOT_FOUND, "NOT_FOUND", "解析任务不存在"),
    USER_NOT_FOUND(40404, HttpStatus.NOT_FOUND, "NOT_FOUND", "用户不存在"),
    SESSION_NOT_FOUND(40405, HttpStatus.NOT_FOUND, "NOT_FOUND", "会话不存在"),
    FRAGMENT_NOT_FOUND(40406, HttpStatus.NOT_FOUND, "NOT_FOUND", "片段不存在"),
    TRANSCRIPTION_SESSION_NOT_FOUND(40407, HttpStatus.NOT_FOUND, "NOT_FOUND", "转写会话不存在"),
    GENERATION_JOB_NOT_FOUND(40408, HttpStatus.NOT_FOUND, "NOT_FOUND", "生成任务不存在"),
    ARTIFACT_NOT_FOUND(40409, HttpStatus.NOT_FOUND, "NOT_FOUND", "产物不存在"),
    INTERACTIVE_RESOURCE_NOT_FOUND(40410, HttpStatus.NOT_FOUND, "NOT_FOUND", "互动资源不存在"),
    GENERATION_SOURCE_NOT_FOUND(40411, HttpStatus.NOT_FOUND, "NOT_FOUND", "生成源文件不存在"),
    INTERACTIVE_RESOURCE_FILE_NOT_FOUND(40412, HttpStatus.NOT_FOUND, "NOT_FOUND", "互动资源文件不存在"),
    NO_FRAGMENTS_FOUND(40413, HttpStatus.NOT_FOUND, "NO_FRAGMENTS_FOUND", "未找到可导出的片段"),
    ORGANIZATION_NOT_FOUND(40414, HttpStatus.NOT_FOUND, "NOT_FOUND", "组织不存在"),
    ORGANIZATION_MEMBER_NOT_FOUND(40415, HttpStatus.NOT_FOUND, "NOT_FOUND", "组织成员不存在"),
    SEMESTER_COURSE_NOT_FOUND(40416, HttpStatus.NOT_FOUND, "NOT_FOUND", "Semester course not found"),
    PREFERENCE_NOT_FOUND(40417, HttpStatus.NOT_FOUND, "NOT_FOUND", "Preference not found"),
    STATUS_CONFLICT(40901, HttpStatus.CONFLICT, "CONFLICT", "资源状态冲突"),
    INSUFFICIENT_BALANCE(40201, HttpStatus.PAYMENT_REQUIRED, "INSUFFICIENT_BALANCE", "余额不足"),
    PAYLOAD_TOO_LARGE(41301, HttpStatus.PAYLOAD_TOO_LARGE, "PAYLOAD_TOO_LARGE", "上传文件过大"),
    UNSUPPORTED_MEDIA_TYPE(41501, HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "文件类型不受支持"),
    VALIDATION_ERROR(42201, HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_ERROR", "请求校验失败"),
    RATE_LIMITED(42901, HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "请求过于频繁"),
    INTERNAL_ERROR(50001, HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "系统内部错误"),
    EXPORT_STORAGE_FAILED(50002, HttpStatus.INTERNAL_SERVER_ERROR, "EXPORT_STORAGE_FAILED", "导出文件存储失败"),
    SERVICE_UNAVAILABLE(50301, HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "服务不可用");

    private final int code;
    private final HttpStatus httpStatus;
    private final String errorType;
    private final String defaultMessage;

    ErrorCode(int code, HttpStatus httpStatus, String errorType, String defaultMessage) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.errorType = errorType;
        this.defaultMessage = defaultMessage;
    }

    public int code() {
        return code;
    }

    public HttpStatus httpStatus() {
        return httpStatus;
    }

    public String errorType() {
        return errorType;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
