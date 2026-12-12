package com.teachingagent.mcp.common;

import java.time.OffsetDateTime;
import java.util.List;

public final class GenerationToolModels {

    private GenerationToolModels() {
    }

    public record CreateGenerationJobResult(
            String generationJobId,
            String status,
            String title
    ) {
    }

    public record UploadSourceResult(
            String generationSourceId,
            String generationJobId,
            String sourceType,
            String status,
            String fileName
    ) {
    }

    public record GenerationJobStatusResult(
            String generationJobId,
            String status,
            Integer progress,
            String resultSummary,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt
    ) {
    }

    public record ArtifactItem(
            String artifactId,
            String artifactType,
            String fileName,
            String status,
            Boolean previewSupported,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt
    ) {
    }

    public record ArtifactsResult(
            List<ArtifactItem> items,
            long total
    ) {
    }

    public record DownloadUrlResult(
            String url,
            OffsetDateTime expiresAt,
            String provider
    ) {
    }
}
