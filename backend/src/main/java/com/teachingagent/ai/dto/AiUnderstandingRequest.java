package com.teachingagent.ai.dto;

import java.util.List;

public record AiUnderstandingRequest(
        String instruction,
        List<String> turns,
        LessonFieldSnapshot fields
) {
    public AiUnderstandingRequest(String instruction) {
        this(instruction, List.of(), null);
    }
}

