package com.teachingagent.infra.adapter;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import com.teachingagent.generation.renderer.ArtifactFileNameResolver;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Component
@ConditionalOnProperty(name = "app.providers.generation-engine", havingValue = "stub", matchIfMissing = true)
public class MockGenerationEngineAdapter implements GenerationEngineAdapter {

    @Override
    public GenerationExecutionResult generate(GenerationExecutionRequest request) {
        if (request.mockFail()) {
            return new GenerationExecutionResult(false, "Mock generation failed by options", null, List.of());
        }
        if (request.fragments() == null || request.fragments().isEmpty()) {
            return new GenerationExecutionResult(false, "No fragments available for generation", null, List.of());
        }

        String merged = request.fragments().stream()
                .sorted((a, b) -> Integer.compare(a.sequenceNo() == null ? 0 : a.sequenceNo(), b.sequenceNo() == null ? 0 : b.sequenceNo()))
                .limit(20)
                .map(f -> "- " + (f.contentText() == null ? "" : f.contentText()))
                .collect(Collectors.joining("\n"));

        String summary = "mock-generated with " + request.fragments().size() + " fragments";
        List<GeneratedArtifact> artifacts = new ArrayList<>();

        if ("SLIDE_DECK".equals(request.jobType())) {
            byte[] pptx = ("PPTX Deck for " + request.title() + "\n" + merged).getBytes(StandardCharsets.UTF_8);
            byte[] markdown = ("# Slides for " + request.title() + "\n" + merged).getBytes(StandardCharsets.UTF_8);
            artifacts.add(new GeneratedArtifact("PPTX", safeName(request.title(), ".pptx"), "application/vnd.openxmlformats-officedocument.presentationml.presentation", pptx));
            artifacts.add(new GeneratedArtifact("MARKDOWN", safeName(request.title(), ".md"), "text/markdown", markdown));
        } else {
            byte[] docx = ("DOCX Lesson Plan for " + request.title() + "\n" + merged).getBytes(StandardCharsets.UTF_8);
            byte[] pdf = ("PDF Lesson Plan for " + request.title() + "\n" + merged).getBytes(StandardCharsets.UTF_8);
            artifacts.add(new GeneratedArtifact("DOCX", safeName(request.title(), ".docx"), "application/vnd.openxmlformats-officedocument.wordprocessingml.document", docx));
            artifacts.add(new GeneratedArtifact("PDF", safeName(request.title(), ".pdf"), "application/pdf", pdf));
        }

        return new GenerationExecutionResult(true, null, summary, artifacts);
    }

    @Override
    public String provider() {
        return "mock";
    }

    private String safeName(String title, String extension) {
        return ArtifactFileNameResolver.resolve(title, null, "generated", extension);
    }
}
