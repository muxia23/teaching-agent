package com.teachingagent.ai.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

/**
 * Semester plan request. {@code onlyWeeks} asks for just those weeks (null: all of them), used to fill in
 * weeks a cut-off answer left out; {@code draftedWeeks} lists the weeks already drafted (topic and key point
 * titles) so the new ones continue the progression without repeating them.
 */
public record AiSemesterPlanRequest(
        String courseName,
        String semester,
        String sourceText,
        JsonNode confirmedGoals,
        int weekCount,
        List<Integer> onlyWeeks,
        JsonNode draftedWeeks
) {
    public AiSemesterPlanRequest(String courseName, String semester, String sourceText, JsonNode confirmedGoals,
                                 int weekCount) {
        this(courseName, semester, sourceText, confirmedGoals, weekCount, null, null);
    }
}
