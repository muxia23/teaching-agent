package com.teachingagent.infra.health;

public record ProviderModesVO(
        String objectStorage,
        String search,
        String parseEngine,
        String pdfExtractor,
        String generationEngine,
        String ai,
        String coursewareRenderer,
        String sessionStore
) {
}
