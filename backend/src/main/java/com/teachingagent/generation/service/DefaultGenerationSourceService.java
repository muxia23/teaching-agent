package com.teachingagent.generation.service;

import com.teachingagent.artifact.enums.ArtifactType;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.generation.enums.GenerationOutputType;
import com.teachingagent.generation.enums.GenerationSourceType;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Map;

@Component
public class DefaultGenerationSourceService {

    private static final String BASE_PATH = "default-generation-sources/red-black-tree/";

    private static final Map<String, AssetDefinition> ASSET_BY_OUTPUT_TYPE = Map.of(
            GenerationOutputType.COURSEWARE.name(),
            new AssetDefinition("courseware-deck.json", "courseware-deck.json", GenerationSourceType.COURSEWARE_DECK_JSON.name(), "application/json",
                    "Red-Black Tree.pptx", "COURSEWARE_PPTX",
                    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                    "Red-Black Tree.pages.json",
                    "Bundled sample slides"),
            GenerationOutputType.SLIDE_DECK.name(),
            new AssetDefinition("courseware-deck.json", "courseware-deck.json", GenerationSourceType.COURSEWARE_DECK_JSON.name(), "application/json",
                    "Red-Black Tree.pptx", "COURSEWARE_PPTX",
                    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                    "Red-Black Tree.pages.json",
                    "Bundled sample slides")
    );

    public DefaultSourceAsset loadForOutputType(String outputType) {
        if (GenerationOutputType.GAME.name().equals(outputType)
                || GenerationOutputType.ANIMATION.name().equals(outputType)) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Only slides can be generated.");
        }
        AssetDefinition definition = ASSET_BY_OUTPUT_TYPE.get(outputType);
        if (definition == null) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "当前 outputType 不支持候补源文件: " + outputType);
        }
        ClassPathResource resource = new ClassPathResource(BASE_PATH + definition.resourcePath());
        if (!resource.exists()) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "候补源文件不存在: " + definition.resourcePath());
        }
        try {
            return new DefaultSourceAsset(
                    definition.sourceType(),
                    definition.fileName(),
                    definition.mimeType(),
                    resource.getInputStream().readAllBytes(),
                    loadDirectArtifact(definition),
                    definition.note()
            );
        } catch (IOException ex) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "读取候补源文件失败: " + definition.resourcePath());
        }
    }

    private DefaultArtifact loadDirectArtifact(AssetDefinition definition) throws IOException {
        if (definition.directArtifactPath() == null || definition.directArtifactPath().isBlank()) {
            return null;
        }
        ClassPathResource artifactResource = new ClassPathResource(BASE_PATH + definition.directArtifactPath());
        if (!artifactResource.exists()) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "候补直出产物不存在: " + definition.directArtifactPath());
        }
        DefaultArtifact preview = null;
        if (definition.previewArtifactPath() != null) {
            ClassPathResource previewResource = new ClassPathResource(BASE_PATH + definition.previewArtifactPath());
            if (!previewResource.exists()) {
                throw new AppException(ErrorCode.INTERNAL_ERROR, "候补预览产物不存在: " + definition.previewArtifactPath());
            }
            preview = new DefaultArtifact(definition.previewArtifactPath(), ArtifactType.COURSEWARE_SVG_PAGES.name(),
                    "application/json", previewResource.getInputStream().readAllBytes(), null);
        }
        return new DefaultArtifact(
                definition.directArtifactPath(),
                definition.directArtifactType(),
                definition.directArtifactMimeType(),
                artifactResource.getInputStream().readAllBytes(),
                preview
        );
    }

    private record AssetDefinition(String resourcePath,
                                   String fileName,
                                   String sourceType,
                                   String mimeType,
                                   String directArtifactPath,
                                   String directArtifactType,
                                   String directArtifactMimeType,
                                   String previewArtifactPath,
                                   String note) {
    }

    /** A ready-made artifact; {@code preview} is an optional companion (SVG pages for slides). */
    public record DefaultArtifact(String fileName,
                                  String artifactType,
                                  String mimeType,
                                  byte[] content,
                                  DefaultArtifact preview) {
    }

    public record DefaultSourceAsset(String sourceType,
                                     String fileName,
                                     String mimeType,
                                     byte[] content,
                                     DefaultArtifact directArtifact,
                                     String note) {
    }
}
