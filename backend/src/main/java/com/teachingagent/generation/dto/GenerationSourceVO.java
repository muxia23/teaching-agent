package com.teachingagent.generation.dto;

import java.time.OffsetDateTime;

public record GenerationSourceVO(
        String id,
        String projectId,
        String generationJobId,
        String sourceType,
        String fileName,
        String mimeType,
        Long fileSize,
        Integer versionNo,
        String checksum,
        String storageProvider,
        String storageKey,
        String status,
        String note,
        String createdBy,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}
