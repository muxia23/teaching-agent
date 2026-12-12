package com.teachingagent.generation.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.teachingagent.artifact.dto.PrimaryArtifactVO;

import java.time.OffsetDateTime;

public record GenerationJobVO(
        String id,
        String projectId,
        String jobType,
        String title,
        String outputType,
        String status,
        Integer progress,
        Integer artifactCount,
        String requestPayload,
        String resultSummary,
        String createdBy,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        OffsetDateTime startedAt,
        OffsetDateTime finishedAt,
        JsonNode contentProfile,
        JsonNode sourceSelection,
        JsonNode selectionSummary,
        JsonNode renderOptions,
        String errorMessage,
        PrimaryArtifactVO primaryArtifact
) {
}
