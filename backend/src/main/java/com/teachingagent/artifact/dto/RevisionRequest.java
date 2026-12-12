package com.teachingagent.artifact.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RevisionRequest(
        @NotBlank(message = "Choose a file to edit.") String sourceArtifactId,
        @NotBlank(message = "The lesson text is empty.")
        @Size(max = 100000, message = "The lesson text is too long.") String text
) {
}
