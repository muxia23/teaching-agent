package com.teachingagent.mcp.common;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public final class GenerationBackendModels {

    private GenerationBackendModels() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ApiResponseEnvelope<T>(int code, String message, String traceId, T data) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BackendErrorResponse(
            int code,
            String message,
            String traceId,
            Integer status,
            String errorType,
            String path,
            OffsetDateTime timestamp,
            List<Map<String, Object>> errors,
            String suggestion
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GenerationJobResponse(
            String id,
            String title,
            String status,
            Integer progress,
            String resultSummary,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GenerationSourceResponse(
            String id,
            String generationJobId,
            String sourceType,
            String status,
            String fileName
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ArtifactResponse(
            String id,
            String artifactType,
            String fileName,
            String status,
            Boolean previewSupported,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AccessLinkResponse(
            String url,
            String provider,
            OffsetDateTime expireAt,
            OffsetDateTime expiresAt
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PageResultResponse<T>(
            List<T> items,
            PageInfoResponse pageInfo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PageInfoResponse(
            int page,
            int pageSize,
            long total,
            int totalPages,
            boolean hasNext
    ) {
    }
}
