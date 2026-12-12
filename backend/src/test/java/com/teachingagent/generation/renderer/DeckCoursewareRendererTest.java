package com.teachingagent.generation.renderer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.generation.entity.GenerationJobEntity;
import com.teachingagent.generation.entity.GenerationSourceEntity;
import com.teachingagent.generation.renderer.pptmaster.PptMasterClient;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;

class DeckCoursewareRendererTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void rendersPptxAndSvgPages() throws Exception {
        PptMasterClient client = Mockito.mock(PptMasterClient.class);
        Mockito.when(client.render(eq("Red-Black Trees"), eq("CS353FZ"), any())).thenReturn(new PptMasterClient.RenderResult(
                "PK".getBytes(), List.of(new PptMasterClient.Page(1, "<svg>1</svg>"), new PptMasterClient.Page(2, "<svg>2</svg>")), List.of()));
        DeckCoursewareRenderer renderer = new DeckCoursewareRenderer(client, mapper);
        GenerationJobEntity job = new GenerationJobEntity();
        job.setTitle("Trees");
        GenerationSourceEntity source = new GenerationSourceEntity();
        source.setSourceType("COURSEWARE_DECK_JSON");
        byte[] deck = "{\"deckTitle\":\"Red-Black Trees\",\"footer\":\"CS353FZ\",\"slides\":[{},{}]}".getBytes(StandardCharsets.UTF_8);

        List<RenderedArtifact> artifacts = renderer.renderAll(new GenerationRenderRequest(job, source, deck));

        assertThat(renderer.supports("COURSEWARE_DECK_JSON")).isTrue();
        assertThat(artifacts).extracting(RenderedArtifact::artifactType).containsExactly("COURSEWARE_PPTX", "COURSEWARE_SVG_PAGES");
        assertThat(artifacts.get(0).fileName()).endsWith(".pptx");
        assertThat(artifacts.get(0).previewSupported()).isFalse();
        assertThat(mapper.readTree(artifacts.get(1).content()).path("pages").get(1).path("svg").asText()).isEqualTo("<svg>2</svg>");
    }
}
