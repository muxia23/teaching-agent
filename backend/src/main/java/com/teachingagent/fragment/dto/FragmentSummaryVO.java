package com.teachingagent.fragment.dto;

import java.time.OffsetDateTime;

public record FragmentSummaryVO(
        String id,
        String projectId,
        String materialId,
        String parseJobId,
        String sourceType,
        Integer sequenceNo,
        String materialTitle,
        String fragmentType,
        FragmentAnchorVO anchor,
        String anchorJson,
        String snippet,
        Double score,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}
