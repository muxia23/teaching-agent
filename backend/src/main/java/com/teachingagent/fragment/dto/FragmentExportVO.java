package com.teachingagent.fragment.dto;

import java.time.OffsetDateTime;

public record FragmentExportVO(
        String fileName,
        String mimeType,
        long fileSize,
        String storageKey,
        String accessLink,
        OffsetDateTime expiresAt
) {
}
