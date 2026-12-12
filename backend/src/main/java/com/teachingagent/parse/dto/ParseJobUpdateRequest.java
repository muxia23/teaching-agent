package com.teachingagent.parse.dto;

import jakarta.validation.constraints.NotBlank;

public record ParseJobUpdateRequest(@NotBlank String desiredStatus) {
}
