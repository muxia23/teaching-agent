package com.teachingagent.ai.dto;

public record AiFragmentSummary(
        String fragmentId,
        String materialId,
        String materialTitle,
        String sourceType,
        String fragmentType,
        Integer sequenceNo,
        String snippet,
        String contentSummary,
        String contentText,
        String anchorJson,
        String locationLabel,
        Integer pageNumber,
        Integer slideNumber,
        Long timestampStartMs,
        Long timestampEndMs,
        Double score
) {
}
