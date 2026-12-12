package com.teachingagent.generation.service;

import com.teachingagent.common.exception.ServiceUnreachableException;
import com.teachingagent.artifact.entity.ArtifactEntity;
import com.teachingagent.artifact.enums.ArtifactStatus;
import com.teachingagent.artifact.enums.ArtifactType;
import com.teachingagent.artifact.repository.ArtifactRepository;
import com.teachingagent.artifact.service.ArtifactStorageService;
import com.teachingagent.generation.entity.GenerationJobEntity;
import com.teachingagent.generation.entity.GenerationSourceEntity;
import com.teachingagent.generation.enums.GenerationJobStatus;
import com.teachingagent.generation.enums.GenerationOutputType;
import com.teachingagent.generation.enums.GenerationSourceStatus;
import com.teachingagent.generation.renderer.ArtifactFileNameResolver;
import com.teachingagent.generation.renderer.RenderedArtifact;
import com.teachingagent.generation.repository.GenerationJobRepository;
import com.teachingagent.generation.repository.GenerationSourceRepository;
import com.teachingagent.infra.time.TimeProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.UUID;

@Component
public class GenerationJobAsyncRunner {

    private final GenerationJobRepository generationJobRepository;
    private final ArtifactRepository artifactRepository;
    private final ArtifactStorageService artifactStorageService;
    private final GenerationSourceRepository generationSourceRepository;
    private final GenerationRenderService generationRenderService;
    private final TimeProvider timeProvider;
    private final long defaultFallbackMinDelayMs;
    private final long defaultFallbackMaxDelayMs;
    private final long coursewareFallbackMinDelayMs;
    private final long coursewareFallbackMaxDelayMs;

    public GenerationJobAsyncRunner(GenerationJobRepository generationJobRepository,
                                    ArtifactRepository artifactRepository,
                                    ArtifactStorageService artifactStorageService,
                                    GenerationSourceRepository generationSourceRepository,
                                    GenerationRenderService generationRenderService,
                                    TimeProvider timeProvider,
                                    @Value("${app.generation.default-fallback-delay-ms.default-min:60000}") long defaultFallbackMinDelayMs,
                                    @Value("${app.generation.default-fallback-delay-ms.default-max:120000}") long defaultFallbackMaxDelayMs,
                                    @Value("${app.generation.default-fallback-delay-ms.courseware-min:240000}") long coursewareFallbackMinDelayMs,
                                    @Value("${app.generation.default-fallback-delay-ms.courseware-max:300000}") long coursewareFallbackMaxDelayMs) {
        this.generationJobRepository = generationJobRepository;
        this.artifactRepository = artifactRepository;
        this.artifactStorageService = artifactStorageService;
        this.generationSourceRepository = generationSourceRepository;
        this.generationRenderService = generationRenderService;
        this.timeProvider = timeProvider;
        this.defaultFallbackMinDelayMs = normalizeMin(defaultFallbackMinDelayMs);
        this.defaultFallbackMaxDelayMs = normalizeMax(defaultFallbackMinDelayMs, defaultFallbackMaxDelayMs);
        this.coursewareFallbackMinDelayMs = normalizeMin(coursewareFallbackMinDelayMs);
        this.coursewareFallbackMaxDelayMs = normalizeMax(coursewareFallbackMinDelayMs, coursewareFallbackMaxDelayMs);
    }

    @Async("generationJobTaskExecutor")
    public void runJob(String generationJobId, String generationSourceId) {
        runJob(generationJobId, generationSourceId, null);
    }

    @Async("generationJobTaskExecutor")
    public void runJob(String generationJobId,
                       String generationSourceId,
                       DefaultGenerationSourceService.DefaultArtifact directArtifact) {
        if (!markRunning(generationJobId, generationSourceId)) {
            return;
        }

        try {
            GenerationJobEntity job = generationJobRepository.findById(generationJobId).orElse(null);
            GenerationSourceEntity source = generationSourceRepository.findById(generationSourceId).orElse(null);
            if (job == null) {
                markSourceFailed(generationSourceId, "generation job not found");
                return;
            }
            if (source == null) {
                markFailed(job, "generation source not found", false);
                return;
            }
            boolean renderQueuedAfterAi = job.getProgress() != null && job.getProgress() >= 70;
            advanceProgress(
                    job.getId(),
                    renderQueuedAfterAi ? 86 : 44,
                    renderQueuedAfterAi ? "Checking the source before rendering" : "Checking the source files"
            );
            maybeDelayDefaultFallback(job, source);
            advanceProgress(
                    job.getId(),
                    renderQueuedAfterAi ? 90 : 68,
                    "Building the preview and export files"
            );
            GenerationRenderService.RenderExecutionResult result = directArtifact == null
                    ? generationRenderService.render(job, source)
                    : directArtifactResult(job, directArtifact);
            List<ArtifactEntity> artifacts = persistArtifacts(job, result.artifacts(), renderQueuedAfterAi);
            markSourceProcessed(generationSourceId);
            advanceProgress(job.getId(), 98, "Exports are saved. Finishing up.");
            markSucceeded(job, result.resultSummary(), artifacts.size());
        } catch (Exception ex) {
            GenerationJobEntity job = generationJobRepository.findById(generationJobId).orElse(null);
            try {
                markSourceFailed(generationSourceId, summarize(ex));
            } catch (Exception ignored) {
                // Keep the generation failure visible even if the source row is gone.
            }
            if (job != null) {
                markFailed(job, summarize(ex), ServiceUnreachableException.isCause(ex));
            }
        }
    }

    @Transactional
    protected boolean markRunning(String generationJobId, String generationSourceId) {
        GenerationJobEntity entity = loadJobWithRetry(generationJobId);
        if (entity == null || GenerationJobStatus.CANCELED.name().equals(entity.getStatus())) {
            return false;
        }
        OffsetDateTime now = timeProvider.now();
        entity.setStatus(GenerationJobStatus.RUNNING.name());
        int currentProgress = entity.getProgress() == null ? 0 : entity.getProgress();
        entity.setProgress(Math.max(currentProgress, currentProgress >= 70 ? 82 : 24));
        entity.setStartedAt(now);
        entity.setUpdatedAt(now);
        entity.setResultSummary(currentProgress >= 70 ? "Source files are ready. Rendering has started." : "The source is attached. Rendering has started.");
        entity.setErrorMessage(null);
        generationJobRepository.updateStatus(entity);
        updateSourceStatus(generationSourceId, GenerationSourceStatus.PROCESSING.name(), null);
        return true;
    }

    private GenerationJobEntity loadJobWithRetry(String generationJobId) {
        for (int i = 0; i < 6; i++) {
            GenerationJobEntity entity = generationJobRepository.findById(generationJobId).orElse(null);
            if (entity != null) {
                return entity;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return null;
    }

    @Transactional
    protected List<ArtifactEntity> persistArtifacts(GenerationJobEntity job,
                                                    List<RenderedArtifact> generatedArtifacts,
                                                    boolean renderQueuedAfterAi) {
        int versionNo = artifactRepository.nextVersionNo(job.getProjectId(), job.getOutputType());
        artifactRepository.deleteByGenerationJobId(job.getId());
        List<ArtifactEntity> artifacts = new ArrayList<>();
        int totalArtifacts = Math.max(1, generatedArtifacts == null ? 0 : generatedArtifacts.size());
        int persistedArtifacts = 0;
        for (RenderedArtifact generated : generatedArtifacts) {
            if (generated == null || generated.content() == null || generated.content().length == 0) {
                continue;
            }

            ArtifactEntity artifact = new ArtifactEntity();
            artifact.setId("art_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
            artifact.setProjectId(job.getProjectId());
            artifact.setGenerationJobId(job.getId());
            artifact.setArtifactType(normalizeArtifactType(generated.artifactType()));
            artifact.setFileName(generated.fileName());
            artifact.setMimeType(generated.mimeType());
            artifact.setFileSize((long) generated.content().length);
            artifact.setVersionNo(versionNo);
            artifact.setPreviewSupported(generated.previewSupported());
            artifact.setStatus(ArtifactStatus.READY.name());
            OffsetDateTime now = timeProvider.now();
            artifact.setCreatedAt(now);
            artifact.setUpdatedAt(now);

            StoredFile storedFile = artifactStorageService.store(
                    job.getProjectId(),
                    job.getId(),
                    artifact.getId(),
                    generated.fileName(),
                    generated.content(),
                    generated.mimeType()
            );
            artifact.setStorageProvider(storedFile.storageProvider());
            artifact.setStorageKey(storedFile.storageKey());
            artifact.setStoragePath(storedFile.storagePath());
            artifact.setChecksum(storedFile.checksum());
            artifactRepository.save(artifact);
            artifacts.add(artifact);
            persistedArtifacts++;
            advanceProgress(
                    job.getId(),
                    calculateArtifactProgress(renderQueuedAfterAi, persistedArtifacts, totalArtifacts),
                    "Saving export file " + persistedArtifacts + "/" + totalArtifacts
            );
        }
        return artifacts;
    }

    @Transactional
    protected void markSucceeded(GenerationJobEntity job, String resultSummary, int artifactCount) {
        OffsetDateTime now = timeProvider.now();
        job.setStatus(GenerationJobStatus.SUCCEEDED.name());
        job.setProgress(100);
        job.setArtifactCount(artifactCount);
        job.setResultSummary(resultSummary == null ? "render-succeeded" : resultSummary);
        job.setErrorMessage(null);
        job.setFinishedAt(now);
        job.setUpdatedAt(now);
        generationJobRepository.updateStatus(job);
    }

    @Transactional
    protected void markFailed(GenerationJobEntity job, String errorMessage, boolean serviceUnreachable) {
        artifactRepository.deleteByGenerationJobId(job.getId());
        OffsetDateTime now = timeProvider.now();
        job.setStatus(GenerationJobStatus.FAILED.name());
        job.setProgress(100);
        job.setResultSummary(serviceUnreachable ? GenerationAiAsyncRunner.SERVICE_UNREACHABLE : "render-failed");
        job.setErrorMessage(errorMessage == null ? "unknown generation error" : errorMessage);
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

    private int calculateArtifactProgress(boolean renderQueuedAfterAi, int persistedArtifacts, int totalArtifacts) {
        int startProgress = renderQueuedAfterAi ? 93 : 82;
        int endProgress = renderQueuedAfterAi ? 97 : 95;
        if (totalArtifacts <= 1) {
            return endProgress;
        }
        double ratio = (double) persistedArtifacts / (double) totalArtifacts;
        return Math.max(startProgress, startProgress + (int) Math.round((endProgress - startProgress) * ratio));
    }

    private boolean isTerminal(String status) {
        return GenerationJobStatus.SUCCEEDED.name().equals(status)
                || GenerationJobStatus.FAILED.name().equals(status)
                || GenerationJobStatus.CANCELED.name().equals(status);
    }

    @Transactional
    protected void markSourceProcessed(String generationSourceId) {
        updateSourceStatus(generationSourceId, GenerationSourceStatus.PROCESSED.name(), null);
    }

    @Transactional
    protected void markSourceFailed(String generationSourceId, String note) {
        updateSourceStatus(generationSourceId, GenerationSourceStatus.FAILED.name(), note);
    }

    private void updateSourceStatus(String generationSourceId, String status, String note) {
        GenerationSourceEntity source = generationSourceRepository.findById(generationSourceId).orElse(null);
        if (source == null) {
            return;
        }
        source.setStatus(status);
        if (note != null && !note.isBlank()) {
            source.setNote(note);
        }
        source.setUpdatedAt(timeProvider.now());
        generationSourceRepository.updateStatus(source);
    }

    private String normalizeArtifactType(String artifactType) {
        if (artifactType == null || artifactType.isBlank()) {
            return ArtifactType.INTERMEDIATE_FILE.name();
        }
        try {
            return ArtifactType.valueOf(artifactType).name();
        } catch (IllegalArgumentException ex) {
            return ArtifactType.INTERMEDIATE_FILE.name();
        }
    }

    private String summarize(Exception ex) {
        String message = ex.getMessage();
        return message == null || message.isBlank() ? ex.getClass().getSimpleName() : message;
    }

    private void maybeDelayDefaultFallback(GenerationJobEntity job, GenerationSourceEntity source) {
        if (!isDefaultFallbackSource(source)) {
            return;
        }
        long delayMs = simulatedDelayMs(job);
        if (delayMs <= 0) {
            return;
        }
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("default fallback render delay interrupted", ex);
        }
    }

    private boolean isDefaultFallbackSource(GenerationSourceEntity source) {
        return source.getNote() != null && source.getNote().contains("Bundled sample");
    }

    private long simulatedDelayMs(GenerationJobEntity job) {
        String outputType = job.getOutputType();
        if (GenerationOutputType.COURSEWARE.name().equals(outputType)
                || GenerationOutputType.SLIDE_DECK.name().equals(outputType)) {
            return randomBetween(coursewareFallbackMinDelayMs, coursewareFallbackMaxDelayMs);
        }
        return randomBetween(defaultFallbackMinDelayMs, defaultFallbackMaxDelayMs);
    }

    private long randomBetween(long min, long max) {
        if (max <= 0) {
            return 0L;
        }
        if (max <= min) {
            return max;
        }
        return ThreadLocalRandom.current().nextLong(min, max + 1);
    }

    private long normalizeMin(long value) {
        return Math.max(0L, value);
    }

    private long normalizeMax(long min, long max) {
        return Math.max(normalizeMin(min), max);
    }

    private GenerationRenderService.RenderExecutionResult directArtifactResult(
            GenerationJobEntity job,
            DefaultGenerationSourceService.DefaultArtifact directArtifact) {
        String fileName = directArtifact.fileName();
        String extension = extensionOf(fileName);
        if (extension != null) {
            fileName = ArtifactFileNameResolver.resolveArtifactFileName(job, fileName, extension);
        }
        List<RenderedArtifact> artifacts = new ArrayList<>();
        artifacts.add(new RenderedArtifact(
                directArtifact.artifactType(),
                fileName,
                directArtifact.mimeType(),
                directArtifact.content(),
                false
        ));
        DefaultGenerationSourceService.DefaultArtifact preview = directArtifact.preview();
        if (preview != null) {
            artifacts.add(new RenderedArtifact(
                    preview.artifactType(),
                    ArtifactFileNameResolver.resolveArtifactFileName(job, preview.fileName(), ".pages.json"),
                    preview.mimeType(),
                    preview.content(),
                    true
            ));
        }
        return new GenerationRenderService.RenderExecutionResult(
                "default-artifact-delivered:" + directArtifact.artifactType(),
                List.copyOf(artifacts)
        );
    }

    private String extensionOf(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return null;
        }
        int lastDot = fileName.lastIndexOf('.');
        if (lastDot < 0 || lastDot == fileName.length() - 1) {
            return null;
        }
        return fileName.substring(lastDot);
    }
}
