package com.teachingagent.material.dto;

import java.util.List;

public record MaterialUpdateRequest(
        String title,
        String description,
        String language,
        String versionLabel,
        List<String> tags
) {
    public boolean isEmptyPatch() {
        return title == null
                && description == null
                && language == null
                && versionLabel == null
                && tags == null;
    }
}
