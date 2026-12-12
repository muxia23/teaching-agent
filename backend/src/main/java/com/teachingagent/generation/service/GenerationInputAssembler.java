package com.teachingagent.generation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.teachingagent.generation.dto.GenerationInputContext;
import com.teachingagent.generation.dto.GenerationSelectionSummary;
import com.teachingagent.generation.dto.SourceSelectionResolutionResult;
import com.teachingagent.generation.entity.GenerationJobEntity;
import com.teachingagent.project.entity.ProjectEntity;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class GenerationInputAssembler {

    public GenerationInputContext assemble(ProjectEntity project,
                                           GenerationJobEntity generationJob,
                                           JsonNode contentProfile,
                                           JsonNode renderOptions,
                                           SourceSelectionResolutionResult resolutionResult) {
        GenerationSelectionSummary selectionSummary = new GenerationSelectionSummary(
                resolutionResult.resolvedMaterialIds(),
                resolutionResult.resolvedFragmentIds(),
                resolutionResult.selectedTranscriptionSessionIds(),
                resolutionResult.resolvedTranscriptSegmentIds(),
                resolutionResult.includeTranscript(),
                resolutionResult.includeReferenceMaterial(),
                resolutionResult.keywordRecallUsed(),
                resolutionResult.keyword(),
                resolutionResult.selectedMaterials().size(),
                resolutionResult.totalFragmentCount(),
                resolutionResult.totalTranscriptCount(),
                totalSourceCount(resolutionResult),
                List.copyOf(resolutionResult.warnings()),
                resolutionMode(resolutionResult),
                resolutionResult.searchBackend()
        );
        return new GenerationInputContext(
                project,
                generationJob,
                resolutionResult.selectedMaterials(),
                resolutionResult.selectedFragments(),
                resolutionResult.selectedTranscriptSegmentIds(),
                contentProfile,
                renderOptions,
                selectionSummary
        );
    }

    private int totalSourceCount(SourceSelectionResolutionResult resolutionResult) {
        return resolutionResult.selectedMaterials().size()
                + resolutionResult.selectedFragments().size()
                + resolutionResult.selectedTranscriptSegmentIds().size();
    }

    private String resolutionMode(SourceSelectionResolutionResult resolutionResult) {
        if (resolutionResult.uploadMode()) {
            return "UPLOAD";
        }
        if (resolutionResult.aiAutoMode()) {
            return "AI_AUTO";
        }
        if (resolutionResult.keywordRecallUsed()) {
            return "KEYWORD_RECALL";
        }
        return "EXPLICIT_SELECTION";
    }
}
