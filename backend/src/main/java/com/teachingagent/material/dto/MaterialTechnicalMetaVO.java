package com.teachingagent.material.dto;

public record MaterialTechnicalMetaVO(
        String checksum,
        Integer pageCount,
        Integer slideCount,
        Integer durationSeconds,
        String detectedLanguage
) {
}
