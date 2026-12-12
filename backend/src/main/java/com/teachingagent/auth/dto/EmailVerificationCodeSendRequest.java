package com.teachingagent.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record EmailVerificationCodeSendRequest(
        @NotBlank(message = "email 不能为空")
        @Email(message = "email 格式非法")
        @Size(max = 128, message = "email 长度不能超过 128")
        String email
) {
}
