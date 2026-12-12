package com.teachingagent.ai.dto;

import com.teachingagent.generation.dto.GenerationSelectionSummary;

public record AiGenerationSummary(
        String generationJobId,
        String jobType,
        String outputType,
        String title,
        String status,
        String createdBy,
        GenerationSelectionSummary sourceSelection
) {
}
