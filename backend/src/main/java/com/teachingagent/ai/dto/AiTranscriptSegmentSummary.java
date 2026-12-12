package com.teachingagent.ai.dto;

public record AiTranscriptSegmentSummary(
        String segmentId,
        String sessionId,
        String sourceMaterialId,
        String parseJobId,
        Integer sequenceNo,
        Long startMs,
        Long endMs,
        String text,
        Boolean isFinal,
        Double confidence
) {
}
