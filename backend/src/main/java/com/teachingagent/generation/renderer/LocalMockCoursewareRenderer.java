package com.teachingagent.generation.renderer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.artifact.enums.ArtifactType;
import com.teachingagent.generation.enums.GenerationSourceType;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Default renderer when no pptmaster-service is configured: turns a deck JSON into plain
 * text-only SVG previews (no PPTX). Used for demos and tests.
 */
@Component
@ConditionalOnProperty(prefix = "app.providers", name = "courseware-renderer", havingValue = "stub", matchIfMissing = true)
public class LocalMockCoursewareRenderer implements CoursewareRenderer {

    private static final int MAX_LINES = 12;
    private static final int MAX_CHARS = 80;

    private final ObjectMapper objectMapper;

    public LocalMockCoursewareRenderer(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean supports(String sourceType) {
        return GenerationSourceType.COURSEWARE_DECK_JSON.name().equals(sourceType);
    }

    @Override
    public RenderedArtifact render(GenerationRenderRequest request) {
        JsonNode deck = SlideDeckJson.readDeck(objectMapper, request.sourceContent());
        List<String> svgs = new ArrayList<>();
        int page = 1;
        for (JsonNode slide : deck.path("slides")) {
            svgs.add(slideSvg(slide, page++));
        }
        return new RenderedArtifact(
                ArtifactType.COURSEWARE_SVG_PAGES.name(),
                ArtifactFileNameResolver.resolveArtifactFileName(request.job(), null, ".pages.json"),
                SlideDeckJson.PAGES_MIME_TYPE,
                SlideDeckJson.pagesJson(objectMapper, svgs),
                true,
                "rendered " + svgs.size() + " text-only preview pages via local-mock (no PPTX)");
    }

    @Override
    public String provider() {
        return "local-mock";
    }

    private String slideSvg(JsonNode slide, int page) {
        List<String> lines = new ArrayList<>();
        slide.path("slots").fields().forEachRemaining(entry -> collect(entry.getValue(), lines));
        StringBuilder svg = new StringBuilder()
                .append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"1280\" height=\"720\" viewBox=\"0 0 1280 720\"")
                .append(" font-family=\"Calibri, Arial, sans-serif\">")
                .append("<rect x=\"0\" y=\"0\" width=\"1280\" height=\"720\" fill=\"#FFFFFF\"/>")
                .append("<text x=\"72\" y=\"88\" fill=\"#24476F\" font-size=\"40\" font-weight=\"bold\">")
                .append(escape(clip(slide.path("title").asText(""))))
                .append("</text>");
        int y = 170;
        for (String line : lines.subList(0, Math.min(lines.size(), MAX_LINES))) {
            svg.append("<text x=\"72\" y=\"").append(y).append("\" fill=\"#1F2933\" font-size=\"26\">")
                    .append(escape(clip(line))).append("</text>");
            y += 40;
        }
        svg.append("<text x=\"1208\" y=\"692\" fill=\"#24476F\" font-size=\"14\" text-anchor=\"end\">")
                .append(page).append("</text></svg>");
        return svg.toString();
    }

    private void collect(JsonNode value, List<String> lines) {
        if (value == null || value.isNull()) {
            return;
        }
        if (value.isTextual()) {
            lines.add(value.asText());
            return;
        }
        if (value.isArray()) {
            value.forEach(item -> collect(item, lines));
            return;
        }
        JsonNode blocks = value.path("blocks");
        if (!blocks.isArray()) {
            if (value.has("text")) {
                lines.add(value.path("text").asText());
            }
            return;
        }
        for (JsonNode block : blocks) {
            switch (block.path("type").asText()) {
                case "heading", "paragraph" -> lines.add(block.path("text").asText());
                case "bullets" -> block.path("items").forEach(item ->
                        lines.add("• " + (item.isTextual() ? item.asText() : item.path("text").asText())));
                case "code" -> lines.addAll(List.of(block.path("code").asText().split("\\R")));
                case "svg" -> lines.add("[diagram]");
                default -> { }
            }
        }
    }

    private String clip(String text) {
        String value = text == null ? "" : text.strip();
        return value.length() <= MAX_CHARS ? value : value.substring(0, MAX_CHARS - 1) + "…";
    }

    private String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
