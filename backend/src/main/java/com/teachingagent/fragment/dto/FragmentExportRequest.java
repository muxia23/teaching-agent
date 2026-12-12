package com.teachingagent.fragment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import java.util.List;

public record FragmentExportRequest(
        @NotBlank(message = "format 不能为空")
        @Pattern(regexp = "(?i)txt|json", message = "format 仅支持 txt 或 json")
        String format,
        List<String> materialIds,
        List<String> fragmentIds,
        String fileName,
        Boolean includeMetadata
) {
    public String normalizedFormat() {
        return format == null ? null : format.trim().toLowerCase();
    }

    public boolean includeMetadataOrDefault() {
        return includeMetadata == null || includeMetadata;
    }
}
