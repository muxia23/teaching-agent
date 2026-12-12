package com.teachingagent.generation.pipeline.quality;

import java.util.Map;

public interface RefinementEditor {

    String refine(String contentType, String originalOutput, QualityReport report);

    default String refine(String contentType, String originalOutput, QualityReport report, Map<String, String> contextHints) {
        return refine(contentType, originalOutput, report);
    }
}
