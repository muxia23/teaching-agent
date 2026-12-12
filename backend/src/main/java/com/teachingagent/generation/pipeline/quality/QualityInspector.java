package com.teachingagent.generation.pipeline.quality;

import com.fasterxml.jackson.databind.JsonNode;

public interface QualityInspector {

    QualityReport inspectGameSpec(JsonNode spec);

    QualityReport inspectAnimationSpec(JsonNode spec);
}
