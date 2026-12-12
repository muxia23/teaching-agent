package com.teachingagent.ai.dto;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * One slide's content request. {@code previousSlide}/{@code previousIssues} are set when the
 * previous attempt failed the layout check and the model must revise it. {@code teacherInstruction}
 * is set when a teacher asks for this slide to be rewritten or added. {@code earlierSlides} holds the
 * slides already written for the same key point, so a continuation builds on them.
 */
public record AiSlideContentRequest(
        AiCoursewareGenerateRequest deck,
        String deckTitle,
        JsonNode outlineSlide,
        int slideCount,
        JsonNode previousSlide,
        JsonNode previousIssues,
        String teacherInstruction,
        JsonNode earlierSlides
) {
    public AiSlideContentRequest(AiCoursewareGenerateRequest deck, String deckTitle, JsonNode outlineSlide,
                                 int slideCount, JsonNode previousSlide, JsonNode previousIssues,
                                 String teacherInstruction) {
        this(deck, deckTitle, outlineSlide, slideCount, previousSlide, previousIssues, teacherInstruction, null);
    }
}
