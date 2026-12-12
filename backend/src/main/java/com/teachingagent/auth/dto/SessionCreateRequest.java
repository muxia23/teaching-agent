package com.teachingagent.auth.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;

public record SessionCreateRequest(
        @JsonAlias("username")
        @NotBlank(message = "email 不能为空") String email,
        @NotBlank(message = "password 不能为空") String password
) {
}
