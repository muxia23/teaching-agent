package com.teachingagent.project.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ProjectUpdateRequest(
        @JsonAlias("title")
        @Size(max = 255)
        String name,
        @Size(max = 64)
        String subject,
        @JsonAlias("stage")
        @Size(max = 64)
        String gradeLevel,
        @Size(max = 64)
        String semester,
        @Size(max = 255)
        String chapterTitle,
        String description,
        @Size(max = 32)
        String status,
        List<String> tags,
        @Size(max = 64)
        String organizationId,
        @JsonAlias("permission")
        @Size(max = 32)
        String visibility
) {
    public boolean isEmptyPatch() {
        return name == null
                && subject == null
                && gradeLevel == null
                && semester == null
                && chapterTitle == null
                && description == null
                && status == null
                && tags == null
                && organizationId == null
                && visibility == null;
    }
}
