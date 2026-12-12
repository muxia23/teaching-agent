package com.teachingagent.ai.dto;

public record AiStyleRequirements(
        String targetFormat,
        String language,
        String audience,
        String tone,
        String lengthHint,
        String extraInstructions
) {
}
