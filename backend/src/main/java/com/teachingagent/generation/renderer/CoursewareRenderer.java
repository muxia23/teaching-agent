package com.teachingagent.generation.renderer;

import java.util.List;

public interface CoursewareRenderer {
    boolean supports(String sourceType);

    RenderedArtifact render(GenerationRenderRequest request);

    default List<RenderedArtifact> renderAll(GenerationRenderRequest request) {
        return List.of(render(request));
    }

    default String provider() {
        return "stub";
    }
}
