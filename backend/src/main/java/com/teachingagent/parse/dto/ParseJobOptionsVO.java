package com.teachingagent.parse.dto;

public record ParseJobOptionsVO(Boolean enableOcr, Boolean enableTranscription, Boolean preserveStructure,
                                Integer chunkSize, Integer chunkOverlap, Boolean mockFail) {
}
