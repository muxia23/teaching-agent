package com.teachingagent.parse.dto;

import java.time.OffsetDateTime;
import java.util.List;

public record ParseJobVO(
        String id,
        String projectId,
        String materialId,
        List<String> materialIds,
        String jobType,
        String parseMode,
        String status,
        int progress,
        String stage,
        String createdBy,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        OffsetDateTime startedAt,
        OffsetDateTime finishedAt,
        String errorMessage,
        String resultSummaryText,
        ParseJobResultSummaryVO resultSummary
) {
}
