package com.teachingagent.generation.dto;

import jakarta.validation.constraints.Min;
import org.springframework.web.multipart.MultipartFile;

public record GenerationSourceUploadRequest(
        MultipartFile file,
        String sourceType,
        String fileName,
        @Min(1) Integer versionNo,
        String checksum,
        String note,
        Boolean autoStartRender
) {
    public int normalizedVersionNo() {
        return versionNo == null ? 1 : versionNo;
    }

    public boolean normalizedAutoStartRender() {
        return autoStartRender == null || autoStartRender;
    }
}
