package com.teachingagent.generation.service;

import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.generation.entity.GenerationJobEntity;
import com.teachingagent.generation.entity.GenerationSourceEntity;
import com.teachingagent.generation.enums.GenerationOutputType;
import com.teachingagent.generation.renderer.CoursewareRenderer;
import com.teachingagent.generation.renderer.GenerationRenderRequest;
import com.teachingagent.generation.renderer.RenderedArtifact;
import com.teachingagent.infra.adapter.ObjectStorageAdapter;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class GenerationRenderService {

    private final CoursewareRenderer coursewareRenderer;
    private final ObjectStorageAdapter objectStorageAdapter;

    public GenerationRenderService(CoursewareRenderer coursewareRenderer,
                                   ObjectStorageAdapter objectStorageAdapter) {
        this.coursewareRenderer = coursewareRenderer;
        this.objectStorageAdapter = objectStorageAdapter;
    }

    public RenderExecutionResult render(GenerationJobEntity job, GenerationSourceEntity source) {
        byte[] content = objectStorageAdapter.readObject(source.getStoragePath());
        if (content == null || content.length == 0) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "源文件内容为空，无法渲染");
        }

        GenerationRenderRequest request = new GenerationRenderRequest(job, source, content);
        if (GenerationOutputType.COURSEWARE.name().equals(job.getOutputType())) {
            if (!coursewareRenderer.supports(source.getSourceType())) {
                throw new AppException(ErrorCode.VALIDATION_ERROR, "当前课件任务不支持该 sourceType: " + source.getSourceType());
            }
            List<RenderedArtifact> artifacts = coursewareRenderer.renderAll(request);
            String summary = resolveSummary(
                    artifacts,
                    "rendered courseware artifacts via " + coursewareRenderer.provider() + " from source " + source.getId()
            );
            return new RenderExecutionResult(
                    summary,
                    artifacts
            );
        }
        if (GenerationOutputType.GAME.name().equals(job.getOutputType())
                || GenerationOutputType.ANIMATION.name().equals(job.getOutputType())) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Only slides can be generated.");
        }
        throw new AppException(ErrorCode.VALIDATION_ERROR, "不支持的 outputType: " + job.getOutputType());
    }

    private String resolveSummary(List<RenderedArtifact> artifacts, String fallback) {
        if (artifacts == null || artifacts.isEmpty()) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "渲染器未生成任何产物");
        }
        return artifacts.stream()
                .map(RenderedArtifact::renderSummary)
                .filter(summary -> summary != null && !summary.isBlank())
                .findFirst()
                .orElse(fallback);
    }

    public record RenderExecutionResult(String resultSummary, List<RenderedArtifact> artifacts) {
    }
}
