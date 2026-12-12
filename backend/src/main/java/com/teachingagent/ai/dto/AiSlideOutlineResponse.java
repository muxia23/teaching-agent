package com.teachingagent.ai.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

/**
 * Slide outline: {@code {deckTitle, language, slides:[{index, layout, title, points[], notes}]}}.
 */
public record AiSlideOutlineResponse(
        boolean success,
        JsonNode outline,
        String resultSummary,
        List<String> warnings,
        String errorCode,
        String errorMessage
) {
}
