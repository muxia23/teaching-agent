package com.teachingagent.generation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.ai.service.SlideProgressListener;
import com.teachingagent.ai.service.AiGeneratedSourceDraft;
import com.teachingagent.ai.service.AiGenerationOrchestratorService;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.common.exception.ServiceUnreachableException;
import com.teachingagent.generation.dto.GenerationInputContext;
import com.teachingagent.generation.dto.SourceSelectionResolutionResult;
import com.teachingagent.generation.entity.GenerationJobEntity;
import com.teachingagent.generation.enums.GenerationJobStatus;
import com.teachingagent.generation.enums.GenerationOutputType;
import com.teachingagent.generation.repository.GenerationJobRepository;
import com.teachingagent.generation.repository.GenerationSourceRepository;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.project.entity.ProjectEntity;
import com.teachingagent.project.service.ProjectService;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;

@Component
public class GenerationAiAsyncRunner {

    /** Job summary when an outside service (AI gateway, slide converter) failed, not the lesson setup. */
    static final String SERVICE_UNREACHABLE = "service-unreachable";

    private final GenerationJobRepository generationJobRepository;
    private final GenerationSourceRepository generationSourceRepository;
    private final GenerationSourceSelectionResolver sourceSelectionResolver;
    private final GenerationInputAssembler generationInputAssembler;
    private final GenerationSourceService generationSourceService;
    private final AiGenerationOrchestratorService aiGenerationOrchestratorService;
    private final ProjectService projectService;
    private final TimeProvider timeProvider;
    private final ObjectMapper objectMapper;
    private final SlideProgressRecorder slideProgress;

    public GenerationAiAsyncRunner(GenerationJobRepository generationJobRepository,
                                   GenerationSourceRepository generationSourceRepository,
                                   GenerationSourceSelectionResolver sourceSelectionResolver,
                                   GenerationInputAssembler generationInputAssembler,
                                   GenerationSourceService generationSourceService,
                                   AiGenerationOrchestratorService aiGenerationOrchestratorService,
                                   ProjectService projectService,
                                   TimeProvider timeProvider,
                                   ObjectMapper objectMapper,
                                   SlideProgressRecorder slideProgress) {
        this.generationJobRepository = generationJobRepository;
        this.generationSourceRepository = generationSourceRepository;
        this.sourceSelectionResolver = sourceSelectionResolver;
        this.generationInputAssembler = generationInputAssembler;
        this.generationSourceService = generationSourceService;
        this.aiGenerationOrchestratorService = aiGenerationOrchestratorService;
        this.projectService = projectService;
        this.timeProvider = timeProvider;
        this.objectMapper = objectMapper;
        this.slideProgress = slideProgress;
    }

    @Async("generationJobTaskExecutor")
    public void runJob(String generationJobId) {
        if (!markGenerating(generationJobId)) {
            return;
        }

        try {
            GenerationJobEntity job = generationJobRepository.findById(generationJobId).orElse(null);
            if (job == null) {
                return;
            }
            advanceProgress(generationJobId, 24, "Reading the lesson setup");
            ProjectEntity project = projectService.getEntity(job.getProjectId());
            JsonNode contentProfile = readJson(job.getContentProfile());
            JsonNode renderOptions = readJson(job.getRenderOptions());
            SourceSelectionResolutionResult resolutionResult = sourceSelectionResolver.resolve(project, readJson(job.getSourceSelection()));
            advanceProgress(generationJobId, 42, "Building the generation context");
            GenerationInputContext inputContext = generationInputAssembler.assemble(
                    project,
                    job,
                    contentProfile,
                    renderOptions,
                    resolutionResult
            );
            advanceProgress(generationJobId, 58, "Writing the first draft");
            AiGeneratedSourceDraft draft = generateDraft(job.getOutputType(), inputContext, slideProgress.listener(job.getId()));
            advanceProgress(generationJobId, 72, "Saving the draft");
            generationSourceService.createGeneratedSource(job.getId(), draft, job.getCreatedBy(), true);
            advanceProgress(generationJobId, 78, "Draft saved. Rendering has started.");
        } catch (Exception ex) {
            GenerationJobEntity job = generationJobRepository.findById(generationJobId).orElse(null);
            if (job != null) {
                markFailed(job, summarize(ex), ServiceUnreachableException.isCause(ex));
            }
        }
    }

    @Transactional
    protected boolean markGenerating(String generationJobId) {
        GenerationJobEntity entity = generationJobRepository.findById(generationJobId).orElse(null);
        if (entity == null
                || GenerationJobStatus.CANCELED.name().equals(entity.getStatus())
                || GenerationJobStatus.SUCCEEDED.name().equals(entity.getStatus())
                || GenerationJobStatus.FAILED.name().equals(entity.getStatus())) {
            return false;
        }
        if (generationSourceRepository.countByGenerationJob(generationJobId) > 0) {
            return false;
        }
        OffsetDateTime now = timeProvider.now();
        entity.setStatus(GenerationJobStatus.RUNNING.name());
        entity.setProgress(12);
        entity.setStartedAt(now);
        entity.setUpdatedAt(now);
        entity.setResultSummary("Reading the lesson setup");
        entity.setErrorMessage(null);
        generationJobRepository.updateStatus(entity);
        return true;
    }

    @Transactional
    protected void markFailed(GenerationJobEntity job, String errorMessage, boolean serviceUnreachable) {
        OffsetDateTime now = timeProvider.now();
        job.setStatus(GenerationJobStatus.FAILED.name());
        job.setProgress(100);
        job.setArtifactCount(0);
        job.setResultSummary(serviceUnreachable ? SERVICE_UNREACHABLE : "ai-generate-source-failed");
        job.setErrorMessage(errorMessage == null || errorMessage.isBlank() ? "unknown ai generation error" : errorMessage);
        job.setFinishedAt(now);
        job.setUpdatedAt(now);
        generationJobRepository.updateStatus(job);
    }

    protected void advanceProgress(String generationJobId, int targetProgress, String resultSummary) {
        GenerationJobEntity entity = generationJobRepository.findById(generationJobId).orElse(null);
        if (entity == null || isTerminal(entity.getStatus())) {
            return;
        }

        int currentProgress = entity.getProgress() == null ? 0 : entity.getProgress();
        int nextProgress = Math.max(currentProgress, Math.min(99, targetProgress));
        boolean summaryChanged = resultSummary != null
                && !resultSummary.isBlank()
                && !resultSummary.equals(entity.getResultSummary());
        if (nextProgress == currentProgress && !summaryChanged) {
            return;
        }

        OffsetDateTime now = timeProvider.now();
        entity.setStatus(GenerationJobStatus.RUNNING.name());
        entity.setProgress(nextProgress);
        if (entity.getStartedAt() == null) {
            entity.setStartedAt(now);
        }
        entity.setUpdatedAt(now);
        if (summaryChanged) {
            entity.setResultSummary(resultSummary);
        }
        entity.setErrorMessage(null);
        generationJobRepository.updateStatus(entity);
    }

    private boolean isTerminal(String status) {
        return GenerationJobStatus.SUCCEEDED.name().equals(status)
                || GenerationJobStatus.FAILED.name().equals(status)
                || GenerationJobStatus.CANCELED.name().equals(status);
    }

    private AiGeneratedSourceDraft generateDraft(String outputType, GenerationInputContext inputContext,
                                                 SlideProgressListener progress) {
        if (GenerationOutputType.COURSEWARE.name().equals(outputType)) {
            return aiGenerationOrchestratorService.generateCoursewareSource(inputContext, progress);
        }
        if (GenerationOutputType.GAME.name().equals(outputType)
                || GenerationOutputType.ANIMATION.name().equals(outputType)) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Only slides can be generated.");
        }
        throw new AppException(ErrorCode.VALIDATION_ERROR, "AI_AUTO 仅支持 COURSEWARE");
    }

    private JsonNode readJson(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(raw);
        } catch (Exception ex) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "generation job persisted invalid json payload");
        }
    }

    private String summarize(Exception ex) {
        String message = ex.getMessage();
        return message == null || message.isBlank() ? ex.getClass().getSimpleName() : message;
    }
}
