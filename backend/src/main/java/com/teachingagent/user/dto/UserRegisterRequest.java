package com.teachingagent.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UserRegisterRequest(
        @NotBlank(message = "email 不能为空")
        @Email(message = "email 格式非法")
        @Size(max = 128, message = "email 长度不能超过 128")
        String email,
        @NotBlank(message = "password 不能为空")
        @Size(min = 8, max = 72, message = "password 长度需在 8 到 72 之间")
        String password,
        @NotBlank(message = "name 不能为空")
        @Size(max = 128, message = "name 长度不能超过 128")
        String name,
        @NotBlank(message = "verificationCode 不能为空")
        @Size(max = 16, message = "verificationCode 长度不能超过 16")
        String verificationCode
) {
}
