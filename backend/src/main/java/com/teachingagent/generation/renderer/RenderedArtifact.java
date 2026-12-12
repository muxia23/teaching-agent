package com.teachingagent.generation.renderer;

public record RenderedArtifact(
        String artifactType,
        String fileName,
        String mimeType,
        byte[] content,
        boolean previewSupported,
        String renderSummary
) {
    public RenderedArtifact(String artifactType,
                            String fileName,
                            String mimeType,
                            byte[] content,
                            boolean previewSupported) {
        this(artifactType, fileName, mimeType, content, previewSupported, null);
    }
}
