package com.teachingagent.ai.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

public record AiCoursewareGenerateRequest(
        AiProjectSummary project,
        AiGenerationSummary generation,
        JsonNode contentProfile,
        JsonNode renderOptions,
        List<AiMaterialSummary> selectedMaterials,
        List<AiFragmentSummary> selectedFragments,
        List<AiTranscriptSegmentSummary> selectedTranscriptSegments,
        AiStyleRequirements styleRequirements
) {
}
