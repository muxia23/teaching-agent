package com.teachingagent.generation.dto;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record GenerationJobCreateRequest(
        @NotBlank(message = "title 不能为空") String title,
        @NotBlank(message = "outputType 不能为空") String outputType,
        @NotNull(message = "contentProfile 不能为空") JsonNode contentProfile,
        @NotNull(message = "sourceSelection 不能为空") JsonNode sourceSelection,
        JsonNode renderOptions
) {
    public String normalizedOutputType() {
        return outputType;
    }
}
