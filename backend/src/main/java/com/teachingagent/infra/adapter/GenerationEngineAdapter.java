package com.teachingagent.infra.adapter;

import java.util.List;

public interface GenerationEngineAdapter {

    GenerationExecutionResult generate(GenerationExecutionRequest request);

    default String provider() {
        return "stub";
    }

    record GenerationExecutionRequest(String generationJobId,
                                      String projectId,
                                      String jobType,
                                      String title,
                                      List<FragmentInput> fragments,
                                      boolean mockFail) {
    }

    record FragmentInput(String fragmentId,
                         String materialId,
                         String fragmentType,
                         String contentText,
                         String anchorJson,
                         Integer sequenceNo) {
    }

    record GeneratedArtifact(String artifactType,
                             String fileName,
                             String mimeType,
                             byte[] content) {
    }

    record GenerationExecutionResult(boolean success,
                                     String errorMessage,
                                     String resultSummary,
                                     List<GeneratedArtifact> artifacts) {
    }
}
