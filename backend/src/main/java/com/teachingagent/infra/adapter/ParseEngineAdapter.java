package com.teachingagent.infra.adapter;

import com.teachingagent.material.entity.MaterialEntity;

import java.util.List;

public interface ParseEngineAdapter {

    ParseExecutionResult parse(ParseExecutionRequest request);

    default String provider() {
        return "stub";
    }

    record ParseExecutionRequest(String parseJobId,
                                 String projectId,
                                 String parseMode,
                                 List<MaterialEntity> materials,
                                 boolean mockFail) {
    }

    record ParseExecutionResult(boolean success,
                                String errorMessage,
                                int totalFragments,
                                int totalCharacters,
                                int succeededMaterials,
                                int failedMaterials,
                                String summaryText,
                                List<ParseOutput> outputs,
                                List<ParsedFragment> fragments) {
        public ParseExecutionResult {
            outputs = outputs == null ? List.of() : List.copyOf(outputs);
            fragments = fragments == null ? List.of() : List.copyOf(fragments);
        }

        public ParseExecutionResult(boolean success,
                                    String errorMessage,
                                    int totalFragments,
                                    int totalCharacters,
                                    int succeededMaterials,
                                    int failedMaterials,
                                    String summaryText,
                                    List<ParsedFragment> fragments) {
            this(success, errorMessage, totalFragments, totalCharacters, succeededMaterials, failedMaterials,
                    summaryText, List.of(), fragments);
        }

        public boolean hasConsumableOutputs() {
            return !outputs.isEmpty() || !fragments.isEmpty();
        }
    }

    record ParseOutput(String materialId,
                       String outputType,
                       String storagePath,
                       String mimeType,
                       Integer sequenceNo,
                       Integer durationSeconds) {
    }

    record ParsedFragment(String materialId,
                          String sourceType,
                          String fragmentType,
                          int sequenceNo,
                          String contentText,
                          String contentSummary,
                          String anchorJson,
                          int tokenCount) {
    }
}
