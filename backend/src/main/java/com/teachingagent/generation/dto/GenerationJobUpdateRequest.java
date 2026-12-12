package com.teachingagent.generation.dto;

import jakarta.validation.constraints.NotBlank;

public record GenerationJobUpdateRequest(@NotBlank String desiredStatus) {
}
