package com.teachingagent.user.dto;

import java.time.OffsetDateTime;

public record UserProfileVO(
        String id,
        String username,
        String name,
        String email,
        String role,
        OffsetDateTime createdAt
) {
}
