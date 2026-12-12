package com.teachingagent.ai.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

public record AiUnderstandingResult(
        boolean success,
        JsonNode structuredParams,
        String resultSummary,
        List<String> warnings,
        String errorCode,
        String errorMessage
) {
}
