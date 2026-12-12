package com.teachingagent.ai.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

public record AiSemesterPlanResponse(
        boolean success,
        JsonNode plan,
        List<String> warnings,
        String errorCode,
        String errorMessage
) {
}
