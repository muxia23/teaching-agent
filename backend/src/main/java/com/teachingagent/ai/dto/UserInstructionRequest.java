package com.teachingagent.ai.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

public record UserInstructionRequest(
        @NotBlank(message = "instruction 不能为空") String instruction,
        List<String> turns,
        LessonFieldSnapshot fields
) {
    public UserInstructionRequest(String instruction) {
        this(instruction, null, null);
    }
}

