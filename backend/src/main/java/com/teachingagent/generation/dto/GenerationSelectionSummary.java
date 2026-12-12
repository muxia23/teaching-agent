package com.teachingagent.generation.dto;

import java.util.List;

public record GenerationSelectionSummary(
        List<String> materialIds,
        List<String> fragmentIds,
        List<String> transcriptionSessionIds,
        List<String> transcriptSegmentIds,
        boolean includeTranscript,
        boolean includeReferenceMaterial,
        boolean keywordRecallUsed,
        String keyword,
        int materialCount,
        int fragmentCount,
        int transcriptCount,
        int totalSourceCount,
        List<String> warnings,
        String resolutionMode,
        String searchBackend
) {
}
