package com.teachingagent.generation.renderer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.generation.entity.GenerationJobEntity;
import com.teachingagent.generation.entity.GenerationSourceEntity;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalMockCoursewareRendererTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final LocalMockCoursewareRenderer renderer = new LocalMockCoursewareRenderer(objectMapper);

    @Test
    void shouldRenderDeckJsonToTextOnlySvgPages() throws Exception {
        byte[] deck = new ClassPathResource("default-generation-sources/red-black-tree/courseware-deck.json")
                .getInputStream().readAllBytes();

        RenderedArtifact artifact = renderer.render(new GenerationRenderRequest(job("Red-Black Trees"), source(), deck));

        assertThat(renderer.supports("COURSEWARE_DECK_JSON")).isTrue();
        assertThat(renderer.supports("COURSEWARE_MARKDOWN")).isFalse();
        assertThat(artifact.artifactType()).isEqualTo("COURSEWARE_SVG_PAGES");
        assertThat(artifact.fileName()).endsWith(".pages.json");
        assertThat(artifact.previewSupported()).isTrue();
        JsonNode pages = objectMapper.readTree(artifact.content()).path("pages");
        assertThat(pages).hasSize(objectMapper.readTree(deck).path("slides").size());
        assertThat(pages.get(0).path("index").asInt()).isEqualTo(1);
        assertThat(pages.get(0).path("svg").asText()).startsWith("<svg").contains("Red-Black Trees");
    }

    @Test
    void shouldEscapeXmlInSlideText() throws Exception {
        String deck = """
                {"slides":[{"layout":"content","title":"A & B < C","slots":{"body":"x > y"}}]}
                """;
        RenderedArtifact artifact = renderer.render(new GenerationRenderRequest(job("t"), source(),
                deck.getBytes(StandardCharsets.UTF_8)));
        String svg = objectMapper.readTree(artifact.content()).path("pages").get(0).path("svg").asText();
        assertThat(svg).contains("A &amp; B &lt; C").contains("x &gt; y");
    }

    @Test
    void shouldRejectDeckWithoutSlides() {
        assertThatThrownBy(() -> renderer.render(new GenerationRenderRequest(job("t"), source(),
                "{\"slides\":[]}".getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(AppException.class);
    }

    private GenerationJobEntity job(String title) {
        GenerationJobEntity job = new GenerationJobEntity();
        job.setTitle(title);
        job.setOutputType("COURSEWARE");
        return job;
    }

    private GenerationSourceEntity source() {
        GenerationSourceEntity source = new GenerationSourceEntity();
        source.setSourceType("COURSEWARE_DECK_JSON");
        source.setFileName("courseware-deck.json");
        return source;
    }
}
