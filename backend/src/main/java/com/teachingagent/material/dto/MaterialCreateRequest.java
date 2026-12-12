package com.teachingagent.material.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

public record MaterialCreateRequest(
        MultipartFile file,
        @JsonAlias("fileName")
        String title,
        String description,
        String language,
        String versionLabel,
        List<String> tags,
        String sourceType,
        String materialType
) {
    public String normalizedSourceType() {
        return sourceType == null || sourceType.isBlank() ? "UPLOAD" : sourceType;
    }
}
