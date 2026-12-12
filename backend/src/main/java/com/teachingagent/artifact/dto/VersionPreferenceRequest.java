package com.teachingagent.artifact.dto;

import jakarta.validation.constraints.NotBlank;

public record VersionPreferenceRequest(
        @NotBlank String family,
        @NotBlank String artifactId
) {
}
