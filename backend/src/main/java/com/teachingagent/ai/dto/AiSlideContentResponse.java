package com.teachingagent.ai.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

/**
 * One slide: {@code {index, layout, title, slots:{name:{blocks:[...]}}, notes}}.
 */
public record AiSlideContentResponse(
        boolean success,
        JsonNode slide,
        List<String> warnings,
        String errorCode,
        String errorMessage
) {
}
