package com.teachingagent.auth.dto;

public record EmailVerificationCodeSendVO(
        String email,
        String scene,
        String provider,
        int expiresIn,
        int resendCooldownSeconds
) {
}
