package com.teachingagent.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record SessionTokenCreateRequest(@NotBlank(message = "refreshToken 不能为空") String refreshToken) {
}
