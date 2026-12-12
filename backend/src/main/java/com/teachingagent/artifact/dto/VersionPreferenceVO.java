package com.teachingagent.artifact.dto;

public record VersionPreferenceVO(
        String family,
        String artifactId,
        Integer versionNo
) {
}
