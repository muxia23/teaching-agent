package com.teachingagent.fragment.dto;

import java.time.OffsetDateTime;
import java.util.List;

public record FragmentDetailVO(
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
        OffsetDateTime updatedAt,
        String contentText,
        String contentSummary,
        Integer tokenCount,
        List<String> keywords,
        FragmentMetadataVO metadata
) {
}
