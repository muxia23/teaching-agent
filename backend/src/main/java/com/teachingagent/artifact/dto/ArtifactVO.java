package com.teachingagent.artifact.dto;

import java.time.OffsetDateTime;

public record ArtifactVO(
        String id,
        String projectId,
        String generationJobId,
        String artifactType,
        String fileName,
        String mimeType,
        Long fileSize,
        Integer versionNo,
        String storageProvider,
        String storageKey,
        String storagePath,
        String status,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        String checksum,
        Boolean previewSupported
) {
}
