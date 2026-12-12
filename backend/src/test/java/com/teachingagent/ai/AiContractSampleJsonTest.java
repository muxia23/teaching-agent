package com.teachingagent.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.ai.dto.AiCoursewareGenerateRequest;
import com.teachingagent.ai.dto.AiSlideContentResponse;
import com.teachingagent.ai.dto.AiSlideOutlineResponse;
import com.teachingagent.ai.dto.AiUnderstandingRequest;
import com.teachingagent.ai.dto.AiUnderstandingResult;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class AiContractSampleJsonTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shouldDeserializeUnderstandSamples() throws Exception {
        AiUnderstandingRequest request = objectMapper.readValue(
                Files.readString(sample("understand-request.json")), AiUnderstandingRequest.class);
        AiUnderstandingResult response = objectMapper.readValue(
                Files.readString(sample("understand-response.json")), AiUnderstandingResult.class);

        assertThat(request.instruction()).contains("荷塘月色");
        assertThat(response.success()).isTrue();
        assertThat(response.structuredParams().path("intent").asText()).isEqualTo("GENERATE_COURSEWARE");
    }

    @Test
    void shouldDeserializeCoursewareSamples() throws Exception {
        AiCoursewareGenerateRequest request = objectMapper.readValue(
                Files.readString(sample("courseware-request.json")), AiCoursewareGenerateRequest.class);
        AiSlideOutlineResponse outline = objectMapper.readValue(
                Files.readString(sample("slide-outline-response.json")), AiSlideOutlineResponse.class);
        AiSlideContentResponse slide = objectMapper.readValue(
                Files.readString(sample("slide-content-response.json")), AiSlideContentResponse.class);

        assertThat(request.generation().outputType()).isEqualTo("COURSEWARE");
        assertThat(outline.outline().path("slides")).hasSize(4);
        assertThat(slide.slide().path("slots").path("body").path("blocks")).hasSize(2);
    }

    private Path sample(String fileName) {
        return Path.of("docs", "demo-samples", "ai-contract", fileName);
    }
}
