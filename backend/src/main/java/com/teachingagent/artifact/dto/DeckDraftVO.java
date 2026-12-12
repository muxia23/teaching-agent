package com.teachingagent.artifact.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Unsaved slide edits: the deck as it stands, its preview pages ({@code {"pages":[...]}}), how many
 * changes are unsaved, what Undo would take back and what Redo would apply again. With every change
 * undone, {@code changeCount} is 0 and deck / pages are null.
 */
public record DeckDraftVO(
        String baseArtifactId,
        int changeCount,
        boolean canUndo,
        boolean canRedo,
        String lastChange,
        String nextRedo,
        JsonNode deck,
        JsonNode pages,
        List<String> warnings,
        OffsetDateTime updatedAt
) {
}
