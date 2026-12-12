package com.teachingagent.material.dto;

import java.time.OffsetDateTime;

public record AccessLinkVO(
        String url,
        String provider,
        String method,
        String accessType,
        OffsetDateTime expireAt,
        OffsetDateTime expiresAt
) {
}
