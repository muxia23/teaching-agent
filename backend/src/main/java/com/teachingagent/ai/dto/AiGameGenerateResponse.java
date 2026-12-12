package com.teachingagent.ai.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

public record AiGameGenerateResponse(
        boolean success,
        JsonNode gameSpec,
        String resultSummary,
        List<String> warnings,
        String errorCode,
        String errorMessage
) {
}
