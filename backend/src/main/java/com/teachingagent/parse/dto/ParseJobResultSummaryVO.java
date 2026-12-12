package com.teachingagent.parse.dto;

public record ParseJobResultSummaryVO(
        Integer totalMaterials,
        Integer succeededMaterials,
        Integer failedMaterials,
        Integer totalFragments,
        Integer totalCharacters
) {
}
