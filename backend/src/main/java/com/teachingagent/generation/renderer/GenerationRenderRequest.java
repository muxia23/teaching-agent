package com.teachingagent.generation.renderer;

import com.teachingagent.generation.entity.GenerationJobEntity;
import com.teachingagent.generation.entity.GenerationSourceEntity;

public record GenerationRenderRequest(
        GenerationJobEntity job,
        GenerationSourceEntity source,
        byte[] sourceContent
) {
}
