package com.teachingagent.artifact.dto;

import com.teachingagent.material.dto.AccessLinkVO;

public record PrimaryArtifactVO(
        String artifactId,
        String artifactType,
        String fileName,
        String mimeType,
        Long fileSize,
        String status,
        Boolean previewSupported,
        AccessLinkVO accessLink
) {
}
