package com.teachingagent.generation.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.teachingagent.fragment.entity.FragmentEntity;
import com.teachingagent.generation.entity.GenerationJobEntity;
import com.teachingagent.material.entity.MaterialEntity;
import com.teachingagent.project.entity.ProjectEntity;

import java.util.List;

public record GenerationInputContext(
        ProjectEntity project,
        GenerationJobEntity generationJob,
        List<MaterialEntity> selectedMaterials,
        List<FragmentEntity> selectedFragments,
        List<String> selectedTranscriptSegmentIds,
        JsonNode contentProfile,
        JsonNode renderOptions,
        GenerationSelectionSummary selectionSummary
) {
}
