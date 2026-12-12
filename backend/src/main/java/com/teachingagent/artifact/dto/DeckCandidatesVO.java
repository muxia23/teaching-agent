package com.teachingagent.artifact.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

/**
 * Versions of one slide written for a teacher's Ask AI request. {@code index} is the 1-based slide
 * position; {@code recommended} is the position in {@code options} the ranking model scored best.
 */
public record DeckCandidatesVO(int index, List<Option> options, int recommended, List<String> warnings) {

    /**
     * One version: the slide, its preview (SVG, null without a renderer), its score (0–100, null when
     * unscored) and, for a one-part change, the Patch.v1 that makes it (null for a whole-slide rewrite).
     */
    public record Option(JsonNode slide, String svg, Integer score, JsonNode patch) {}
}
