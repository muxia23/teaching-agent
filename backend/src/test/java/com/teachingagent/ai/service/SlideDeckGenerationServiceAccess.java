package com.teachingagent.ai.service;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

/** Test access to package-private helpers of {@link SlideDeckGenerationService}. */
public final class SlideDeckGenerationServiceAccess {

    private SlideDeckGenerationServiceAccess() {
    }

    public static List<Integer> groupSizes(JsonNode slides) {
        return SlideDeckGenerationService.groups(slides).stream().map(List::size).toList();
    }
}
