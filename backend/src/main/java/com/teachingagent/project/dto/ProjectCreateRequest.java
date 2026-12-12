package com.teachingagent.project.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ProjectCreateRequest(
        @JsonAlias("title")
        @NotBlank @Size(max = 255) String name,
        @NotBlank @Size(max = 64) String subject,
        @JsonAlias("stage")
        String gradeLevel,
        String semester,
        String chapterTitle,
        String description,
        List<String> tags,
        @Size(max = 64) String organizationId,
        @JsonAlias("permission")
        @Size(max = 32) String visibility
) {
}
