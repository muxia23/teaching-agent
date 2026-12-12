package com.teachingagent.ai.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

public record AiAnimationGenerateResponse(
        boolean success,
        JsonNode animationSpec,
        String resultSummary,
        List<String> warnings,
        String errorCode,
        String errorMessage
) {
}
