package com.teachingagent.ai.service;

import java.util.List;

public record AiGeneratedSourceDraft(
        String sourceType,
        String fileName,
        String mimeType,
        byte[] content,
        String resultSummary,
        List<String> warnings
) {
}
