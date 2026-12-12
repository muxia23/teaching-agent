package com.teachingagent.generation.renderer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.artifact.enums.ArtifactType;
import com.teachingagent.generation.enums.GenerationSourceType;
import com.teachingagent.generation.renderer.pptmaster.PptMasterClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Renders a COURSEWARE_DECK_JSON source through pptmaster-service into an editable PPTX
 * (the primary file) plus per-page SVGs for web preview.
 */
@Component
@ConditionalOnProperty(prefix = "app.providers", name = "courseware-renderer", havingValue = "pptmaster")
public class DeckCoursewareRenderer implements CoursewareRenderer {

    static final String PPTX_MIME = "application/vnd.openxmlformats-officedocument.presentationml.presentation";

    private final PptMasterClient client;
    private final ObjectMapper objectMapper;

    public DeckCoursewareRenderer(PptMasterClient client, ObjectMapper objectMapper) {
        this.client = client;
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean supports(String sourceType) {
        return GenerationSourceType.COURSEWARE_DECK_JSON.name().equals(sourceType);
    }

    @Override
    public List<RenderedArtifact> renderAll(GenerationRenderRequest request) {
        JsonNode deck = SlideDeckJson.readDeck(objectMapper, request.sourceContent());
        String title = SlideDeckJson.deckTitle(deck, request.job().getTitle());
        PptMasterClient.RenderResult result = client.render(title, deck.path("footer").asText(""), deck.path("slides"));
        String summary = "rendered " + result.pages().size() + " slides via pptmaster"
                + (result.warnings().isEmpty() ? "" : " (" + result.warnings().size() + " layout warnings)");
        RenderedArtifact pptx = new RenderedArtifact(
                ArtifactType.COURSEWARE_PPTX.name(),
                ArtifactFileNameResolver.resolveArtifactFileName(request.job(), null, ".pptx"),
                PPTX_MIME,
                result.pptx(),
                false,
                summary);
        RenderedArtifact pages = new RenderedArtifact(
                ArtifactType.COURSEWARE_SVG_PAGES.name(),
                ArtifactFileNameResolver.resolveArtifactFileName(request.job(), null, ".pages.json"),
                SlideDeckJson.PAGES_MIME_TYPE,
                SlideDeckJson.pagesJson(objectMapper, result.pages().stream().map(PptMasterClient.Page::svg).toList()),
                true,
                summary);
        return List.of(pptx, pages);
    }

    @Override
    public RenderedArtifact render(GenerationRenderRequest request) {
        return renderAll(request).get(0);
    }

    @Override
    public String provider() {
        return "pptmaster";
    }
}
