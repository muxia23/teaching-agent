package com.teachingagent.auth.dto;

public record SessionTokenBundleVO(
        String tokenType,
        String accessToken,
        int expiresIn,
        String refreshToken,
        int refreshExpiresIn,
        UserSummaryVO user
) {
}
