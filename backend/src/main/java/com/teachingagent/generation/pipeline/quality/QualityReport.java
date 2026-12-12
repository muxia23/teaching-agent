package com.teachingagent.generation.pipeline.quality;

import java.util.List;

public class QualityReport {

    private final boolean passed;
    private final int overallScore;
    private final String summary;
    private final List<String> issues;

    public QualityReport(boolean passed, int overallScore, String summary, List<String> issues) {
        this.passed = passed;
        this.overallScore = overallScore;
        this.summary = summary;
        this.issues = issues == null ? List.of() : List.copyOf(issues);
    }

    public boolean isPassed() {
        return passed;
    }

    public int getOverallScore() {
        return overallScore;
    }

    public String getSummary() {
        return summary;
    }

    public List<String> getIssues() {
        return issues;
    }
}
