package com.teachingagent.artifact.dto;

import jakarta.validation.constraints.NotNull;

/** A teacher's slide-editing choices for one lesson. */
public record DeckSettingsVO(@NotNull Boolean autoSave) {
}
