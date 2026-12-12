package com.teachingagent.ai.dto;

import java.util.List;

public record AiMaterialSummary(
        String materialId,
        String materialType,
        String title,
        String fileName,
        String fileType,
        String mimeType,
        String language,
        String parseStatus,
        String description,
        List<String> tags,
        Integer pageCount,
        Integer slideCount,
        Integer durationSeconds
) {
}
