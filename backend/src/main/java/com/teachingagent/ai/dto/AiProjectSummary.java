package com.teachingagent.ai.dto;

import java.util.List;

public record AiProjectSummary(
        String projectId,
        String name,
        String subject,
        String gradeLevel,
        String semester,
        String chapterTitle,
        String description,
        List<String> tags
) {
}
