package com.teachingagent.common.api;

public record FieldError(String field, String location, String reason, Object rejectedValue, String rule) {
}
