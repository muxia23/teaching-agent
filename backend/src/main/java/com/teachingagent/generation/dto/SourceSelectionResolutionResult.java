package com.teachingagent.generation.dto;

import com.teachingagent.fragment.entity.FragmentEntity;
import com.teachingagent.material.entity.MaterialEntity;

import java.util.List;

public record SourceSelectionResolutionResult(
        List<MaterialEntity> selectedMaterials,
        List<FragmentEntity> selectedFragments,
        List<String> selectedTranscriptionSessionIds,
        List<String> selectedTranscriptSegmentIds,
        List<String> resolvedMaterialIds,
        List<String> resolvedFragmentIds,
        List<String> resolvedTranscriptSegmentIds,
        int totalFragmentCount,
        int totalTranscriptCount,
        List<String> warnings,
        boolean uploadMode,
        boolean aiAutoMode,
        boolean keywordRecallUsed,
        String keyword,
        boolean includeTranscript,
        boolean includeReferenceMaterial,
        String searchBackend
) {
}
