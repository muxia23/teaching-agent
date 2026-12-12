package com.teachingagent.material.dto;

import java.time.OffsetDateTime;
import java.util.List;

public record MaterialVO(
        String id,
        String projectId,
        String uploadedBy,
        String materialType,
        String fileName,
        String title,
        String originalFileName,
        String fileType,
        String mimeType,
        long fileSize,
        String uploadStatus,
        String language,
        String parseStatus,
        String storageProvider,
        String storageKey,
        String storagePath,
        String versionLabel,
        List<String> tags,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        String description,
        String latestParseJobId,
        OffsetDateTime latestParsedAt,
        MaterialTechnicalMetaVO technicalMeta
) {
}
