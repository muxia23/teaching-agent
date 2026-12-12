package com.teachingagent.project.dto;

public record ProjectMetricsVO(
        int materialCount,
        int parsedMaterialCount,
        int fragmentCount,
        int parseJobCount,
        int generationJobCount,
        int artifactCount,
        int interactiveResourceCount
) {
}
