package com.teachingagent.generation.service;

import com.teachingagent.ai.service.AiGeneratedSourceDraft;
import com.teachingagent.auth.security.CurrentUser;
import com.teachingagent.auth.security.CurrentUserContext;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.common.pagination.PageInfo;
import com.teachingagent.common.pagination.PageResult;
import com.teachingagent.generation.dto.GenerationSourceUploadRequest;
import com.teachingagent.generation.dto.GenerationSourceVO;
import com.teachingagent.generation.entity.GenerationJobEntity;
import com.teachingagent.generation.entity.GenerationSourceEntity;
import com.teachingagent.generation.enums.GenerationJobStatus;
import com.teachingagent.generation.enums.GenerationOutputType;
import com.teachingagent.generation.enums.GenerationSourceStatus;
import com.teachingagent.generation.enums.GenerationSourceType;
import com.teachingagent.generation.repository.GenerationJobRepository;
import com.teachingagent.generation.repository.GenerationSourceRepository;
import com.teachingagent.infra.adapter.ObjectStorageAdapter;
import com.teachingagent.infra.adapter.TikaAdapter;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.material.dto.AccessLinkVO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.UUID;

@Service
public class GenerationSourceService {

    private static final long MAX_SOURCE_SIZE_BYTES = 20L * 1024L * 1024L;
    private static final int ACCESS_LINK_EXPIRE_SECONDS = 1800;

    private final GenerationJobService generationJobService;
    private final GenerationJobRepository generationJobRepository;
    private final GenerationSourceRepository generationSourceRepository;
    private final GenerationSourceStorageService generationSourceStorageService;
    private final GenerationJobAsyncRunner generationJobAsyncRunner;
    private final DefaultGenerationSourceService defaultGenerationSourceService;
    private final ObjectStorageAdapter objectStorageAdapter;
    private final TikaAdapter tikaAdapter;
    private final TimeProvider timeProvider;
    private final long defaultSourceResponseDelayMs;

    public GenerationSourceService(GenerationJobService generationJobService,
                                   GenerationJobRepository generationJobRepository,
                                   GenerationSourceRepository generationSourceRepository,
                                   GenerationSourceStorageService generationSourceStorageService,
                                   GenerationJobAsyncRunner generationJobAsyncRunner,
                                   DefaultGenerationSourceService defaultGenerationSourceService,
                                   ObjectStorageAdapter objectStorageAdapter,
                                   TikaAdapter tikaAdapter,
                                   TimeProvider timeProvider,
                                   @Value("${app.generation.default-source-response-delay-ms:2500}") long defaultSourceResponseDelayMs) {
        this.generationJobService = generationJobService;
        this.generationJobRepository = generationJobRepository;
        this.generationSourceRepository = generationSourceRepository;
        this.generationSourceStorageService = generationSourceStorageService;
        this.generationJobAsyncRunner = generationJobAsyncRunner;
        this.defaultGenerationSourceService = defaultGenerationSourceService;
        this.objectStorageAdapter = objectStorageAdapter;
        this.tikaAdapter = tikaAdapter;
        this.timeProvider = timeProvider;
        this.defaultSourceResponseDelayMs = Math.max(0L, defaultSourceResponseDelayMs);
    }

    @Transactional
    public GenerationSourceVO upload(String generationJobId, GenerationSourceUploadRequest request) {
        GenerationJobEntity job = generationJobService.requireWritableJob(generationJobId);
        rejectUnsupportedGeneration(job.getOutputType());
        ensureUploadable(job);

        CurrentUser currentUser = CurrentUserContext.get();
        if (currentUser == null) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }

        ResolvedUploadPayload payload = resolveUploadPayload(job, request);
        maybeDelayDefaultSourceResponse(payload);
        byte[] content = payload.content();
        if (content == null || content.length == 0) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "源文件大小必须大于 0");
        }
        if (content.length > MAX_SOURCE_SIZE_BYTES) {
            throw new AppException(ErrorCode.PAYLOAD_TOO_LARGE, "源文件大小超过限制");
        }

        String sourceType = payload.sourceType();
        validateOutputCompatibility(job.getOutputType(), sourceType);
        int versionNo = request.normalizedVersionNo();
        if (generationSourceRepository.countByJobAndVersion(generationJobId, versionNo) > 0) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "同一生成任务下 versionNo 已存在");
        }

        String resolvedFileName = resolveFileName(request.fileName(), payload.originalFileName(), sourceType);
        String mimeType = payload.mimeType() == null || payload.mimeType().isBlank()
                ? detectMimeType(payload.file(), resolvedFileName, content)
                : payload.mimeType().trim();
        validateMimeType(sourceType, resolvedFileName, mimeType);
        validateChecksum(request.checksum(), content);

        String sourceId = "gsrc_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        StoredFile storedFile = generationSourceStorageService.store(
                job.getProjectId(),
                generationJobId,
                sourceId,
                versionNo,
                resolvedFileName,
                content,
                mimeType
        );

        OffsetDateTime now = timeProvider.now();
        GenerationSourceEntity source = new GenerationSourceEntity();
        source.setId(sourceId);
        source.setProjectId(job.getProjectId());
        source.setGenerationJobId(job.getId());
        source.setSourceType(sourceType);
        source.setFileName(resolvedFileName);
        source.setMimeType(mimeType);
        source.setFileSize((long) content.length);
        source.setVersionNo(versionNo);
        source.setChecksum(storedFile.checksum());
        source.setStorageProvider(storedFile.storageProvider());
        source.setStorageKey(storedFile.storageKey());
        source.setStoragePath(storedFile.storagePath());
        source.setStatus(GenerationSourceStatus.UPLOADED.name());
        source.setNote(payload.note());
        source.setCreatedBy(currentUser.id());
        source.setCreatedAt(now);
        source.setUpdatedAt(now);
        generationSourceRepository.save(source);

        if (request.normalizedAutoStartRender()) {
            if (shouldBypassRendering(payload)) {
                dispatchAfterCommit(() -> generationJobAsyncRunner.runJob(job.getId(), source.getId(), payload.directArtifact()));
            } else {
                dispatchAfterCommit(() -> generationJobAsyncRunner.runJob(job.getId(), source.getId()));
            }
        }

        return toVO(source);
    }

    public PageResult<GenerationSourceVO> listByGenerationJob(String generationJobId, int page, int pageSize) {
        generationJobService.requireReadableJob(generationJobId);
        var items = generationSourceRepository.listByGenerationJob(generationJobId, page, pageSize)
                .stream()
                .map(this::toVO)
                .toList();
        long total = generationSourceRepository.countByGenerationJob(generationJobId);
        return new PageResult<>(items, PageInfo.of(page, pageSize, total));
    }

    public GenerationSourceVO get(String generationSourceId) {
        return toVO(requireReadableSource(generationSourceId));
    }

    public AccessLinkVO getAccessLink(String generationSourceId) {
        GenerationSourceEntity source = requireReadableSource(generationSourceId);
        if (!GenerationSourceStatus.UPLOADED.name().equals(source.getStatus())
                && !GenerationSourceStatus.PROCESSED.name().equals(source.getStatus())) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "源文件尚未完成上传，暂不可获取访问链接");
        }
        if (source.getStoragePath() == null || source.getStoragePath().isBlank()) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "源文件存储路径不存在");
        }
        ObjectStorageAdapter.SignedAccessLink link =
                objectStorageAdapter.signGetLink(source.getStoragePath(), ACCESS_LINK_EXPIRE_SECONDS);
        return new AccessLinkVO(
                link.url(),
                source.getStorageProvider() == null ? objectStorageAdapter.provider() : source.getStorageProvider(),
                link.method(),
                "PRESIGNED_URL",
                link.expiresAt(),
                link.expiresAt()
        );
    }

    public GenerationSourceEntity getEntity(String generationSourceId) {
        return generationSourceRepository.findById(generationSourceId)
                .orElseThrow(() -> new AppException(ErrorCode.GENERATION_SOURCE_NOT_FOUND));
    }

    @Transactional
    public GenerationSourceVO createGeneratedSource(String generationJobId,
                                                    AiGeneratedSourceDraft draft,
                                                    String createdBy,
                                                    boolean autoStartRender) {
        GenerationJobEntity job = generationJobService.getEntity(generationJobId);
        rejectUnsupportedGeneration(job.getOutputType());
        ensureCreatableBySystem(job);
        if (draft == null) {
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "AI generation returned null source draft");
        }
        byte[] content = draft.content();
        if (content == null || content.length == 0) {
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "AI generation returned empty source content");
        }
        if (content.length > MAX_SOURCE_SIZE_BYTES) {
            throw new AppException(ErrorCode.PAYLOAD_TOO_LARGE, "AI generated source exceeds size limit");
        }

        String sourceType = normalizeSourceType(draft.sourceType());
        validateOutputCompatibility(job.getOutputType(), sourceType);
        int versionNo = nextAvailableVersion(generationJobId);
        String resolvedFileName = resolveFileName(draft.fileName(), draft.fileName(), sourceType);
        String mimeType = draft.mimeType() == null || draft.mimeType().isBlank() ? defaultMimeType(sourceType) : draft.mimeType().trim();
        validateMimeType(sourceType, resolvedFileName, mimeType);

        String sourceId = "gsrc_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        StoredFile storedFile = generationSourceStorageService.store(
                job.getProjectId(),
                generationJobId,
                sourceId,
                versionNo,
                resolvedFileName,
                content,
                mimeType
        );

        OffsetDateTime now = timeProvider.now();
        GenerationSourceEntity source = new GenerationSourceEntity();
        source.setId(sourceId);
        source.setProjectId(job.getProjectId());
        source.setGenerationJobId(job.getId());
        source.setSourceType(sourceType);
        source.setFileName(resolvedFileName);
        source.setMimeType(mimeType);
        source.setFileSize((long) content.length);
        source.setVersionNo(versionNo);
        source.setChecksum(storedFile.checksum());
        source.setStorageProvider(storedFile.storageProvider());
        source.setStorageKey(storedFile.storageKey());
        source.setStoragePath(storedFile.storagePath());
        source.setStatus(GenerationSourceStatus.UPLOADED.name());
        source.setNote(buildGeneratedNote(draft));
        source.setCreatedBy(createdBy == null || createdBy.isBlank() ? "system-ai" : createdBy);
        source.setCreatedAt(now);
        source.setUpdatedAt(now);
        generationSourceRepository.save(source);

        if (autoStartRender) {
            dispatchAfterCommit(() -> generationJobAsyncRunner.runJob(job.getId(), source.getId()));
        }

        return toVO(source);
    }

    private GenerationSourceEntity requireReadableSource(String generationSourceId) {
        GenerationSourceEntity source = getEntity(generationSourceId);
        generationJobService.requireReadableProject(source.getProjectId());
        return source;
    }

    @Transactional
    public void markProcessing(String generationSourceId) {
        GenerationSourceEntity source = getEntity(generationSourceId);
        source.setStatus(GenerationSourceStatus.PROCESSING.name());
        source.setUpdatedAt(timeProvider.now());
        generationSourceRepository.updateStatus(source);
    }

    @Transactional
    public void markProcessed(String generationSourceId) {
        GenerationSourceEntity source = getEntity(generationSourceId);
        source.setStatus(GenerationSourceStatus.PROCESSED.name());
        source.setUpdatedAt(timeProvider.now());
        generationSourceRepository.updateStatus(source);
    }

    @Transactional
    public void markFailed(String generationSourceId, String note) {
        GenerationSourceEntity source = getEntity(generationSourceId);
        source.setStatus(GenerationSourceStatus.FAILED.name());
        source.setNote(note == null || note.isBlank() ? source.getNote() : note);
        source.setUpdatedAt(timeProvider.now());
        generationSourceRepository.updateStatus(source);
    }

    private GenerationSourceVO toVO(GenerationSourceEntity entity) {
        return new GenerationSourceVO(
                entity.getId(),
                entity.getProjectId(),
                entity.getGenerationJobId(),
                entity.getSourceType(),
                entity.getFileName(),
                entity.getMimeType(),
                entity.getFileSize(),
                entity.getVersionNo(),
                entity.getChecksum(),
                entity.getStorageProvider(),
                entity.getStorageKey(),
                entity.getStatus(),
                entity.getNote(),
                entity.getCreatedBy(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    private void ensureUploadable(GenerationJobEntity job) {
        if (job == null) {
            throw new AppException(ErrorCode.GENERATION_JOB_NOT_FOUND);
        }
        if (GenerationJobStatus.SUCCEEDED.name().equals(job.getStatus())
                || GenerationJobStatus.FAILED.name().equals(job.getStatus())
                || GenerationJobStatus.CANCELED.name().equals(job.getStatus())) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "当前生成任务已结束，不能再上传源文件");
        }
        if (GenerationJobStatus.RUNNING.name().equals(job.getStatus())) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "当前生成任务正在渲染，暂不接受新的源文件");
        }
    }

    private void ensureCreatableBySystem(GenerationJobEntity job) {
        if (job == null) {
            throw new AppException(ErrorCode.GENERATION_JOB_NOT_FOUND);
        }
        if (GenerationJobStatus.SUCCEEDED.name().equals(job.getStatus())
                || GenerationJobStatus.FAILED.name().equals(job.getStatus())
                || GenerationJobStatus.CANCELED.name().equals(job.getStatus())) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "当前生成任务已结束，不能再写入 AI 生成源文件");
        }
    }

    private ResolvedUploadPayload resolveUploadPayload(GenerationJobEntity job, GenerationSourceUploadRequest request) {
        MultipartFile file = request.file();
        if (shouldUseDefaultSource(file)) {
            DefaultGenerationSourceService.DefaultSourceAsset asset = defaultGenerationSourceService.loadForOutputType(job.getOutputType());
            return new ResolvedUploadPayload(
                    normalizeSourceType(asset.sourceType()),
                    asset.fileName(),
                    asset.content(),
                    asset.mimeType(),
                    mergeNotes(request.note(), asset.note()),
                    null,
                    asset.directArtifact()
            );
        }
        if (file == null) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "源文件不能为空");
        }
        if (file.getSize() <= 0) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "源文件大小必须大于 0");
        }
        String sourceType = resolveSourceType(job.getOutputType(), request.sourceType(), file.getOriginalFilename());
        return new ResolvedUploadPayload(
                sourceType,
                file.getOriginalFilename(),
                readBytes(file),
                null,
                request.note(),
                file,
                null
        );
    }

    private boolean shouldBypassRendering(ResolvedUploadPayload payload) {
        // Bundled default courseware already ships with a ready-made PPTX artifact.
        // When the client omits the source file, deliver that artifact directly instead
        // of calling the PPT conversion service.
        return payload.file() == null
                && payload.directArtifact() != null
                && payload.directArtifact().content() != null
                && payload.directArtifact().content().length > 0;
    }

    private void maybeDelayDefaultSourceResponse(ResolvedUploadPayload payload) {
        if (payload.file() != null || defaultSourceResponseDelayMs <= 0) {
            return;
        }
        try {
            Thread.sleep(defaultSourceResponseDelayMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AppException(ErrorCode.INTERNAL_ERROR, "默认源文件回退等待被中断");
        }
    }

    private boolean shouldUseDefaultSource(MultipartFile file) {
        return file == null || file.isEmpty();
    }

    private String normalizeSourceType(String sourceType) {
        try {
            return GenerationSourceType.valueOf(sourceType).name();
        } catch (Exception ex) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "sourceType 取值非法: " + sourceType);
        }
    }

    private String resolveSourceType(String outputType, String requestedSourceType, String fileName) {
        if (requestedSourceType != null && !requestedSourceType.isBlank()) {
            return normalizeSourceType(requestedSourceType);
        }
        return inferSourceType(outputType, fileName);
    }

    private String inferSourceType(String outputType, String fileName) {
        if (GenerationOutputType.COURSEWARE.name().equals(outputType) || GenerationOutputType.SLIDE_DECK.name().equals(outputType)) {
            return GenerationSourceType.COURSEWARE_DECK_JSON.name();
        }
        rejectUnsupportedGeneration(outputType);
        throw new AppException(ErrorCode.VALIDATION_ERROR, "不支持的 outputType: " + outputType);
    }

    private void validateOutputCompatibility(String outputType, String sourceType) {
        if (GenerationOutputType.COURSEWARE.name().equals(outputType)) {
            if (GenerationSourceType.COURSEWARE_DECK_JSON.name().equals(sourceType)) {
                return;
            }
            throw new AppException(ErrorCode.VALIDATION_ERROR, "COURSEWARE 仅支持 COURSEWARE_DECK_JSON");
        }
        rejectUnsupportedGeneration(outputType);
        throw new AppException(ErrorCode.VALIDATION_ERROR, "不支持的 outputType: " + outputType);
    }

    private void rejectUnsupportedGeneration(String outputType) {
        if (GenerationOutputType.GAME.name().equals(outputType)
                || GenerationOutputType.ANIMATION.name().equals(outputType)) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Only slides can be generated.");
        }
    }

    private String resolveFileName(String requestFileName, String originalFileName, String sourceType) {
        String candidate = requestFileName;
        if (candidate == null || candidate.isBlank()) {
            candidate = originalFileName;
        }
        if (candidate == null || candidate.isBlank()) {
            candidate = defaultFileName(sourceType);
        }
        return candidate.trim();
    }

    private String defaultFileName(String sourceType) {
        return switch (GenerationSourceType.valueOf(sourceType)) {
            case COURSEWARE_MARKDOWN -> "courseware.md";
            case COURSEWARE_DECK_JSON -> "courseware-deck.json";
            case GAME_SPEC_JSON -> "game-spec.json";
            case GAME_HTML -> "game.html";
            case ANIMATION_SPEC_JSON -> "animation-spec.json";
            case ANIMATION_HTML -> "animation.html";
            case COURSEWARE_OUTLINE_JSON -> "courseware.json";
            case TEMPLATE_ASSET_ZIP -> "template-assets.zip";
        };
    }

    private String defaultMimeType(String sourceType) {
        return switch (GenerationSourceType.valueOf(sourceType)) {
            case COURSEWARE_MARKDOWN -> "text/markdown";
            case GAME_SPEC_JSON, ANIMATION_SPEC_JSON, COURSEWARE_OUTLINE_JSON, COURSEWARE_DECK_JSON -> "application/json";
            case GAME_HTML, ANIMATION_HTML -> "text/html";
            case TEMPLATE_ASSET_ZIP -> "application/zip";
        };
    }

    private byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "读取源文件失败");
        }
    }

    private String detectMimeType(MultipartFile file, String fileName, byte[] content) {
        if (file != null && file.getContentType() != null && !file.getContentType().isBlank()) {
            return file.getContentType();
        }
        try {
            return tikaAdapter.detectMimeType(content, fileName);
        } catch (Exception ex) {
            return "application/octet-stream";
        }
    }

    private void validateMimeType(String sourceType, String fileName, String mimeType) {
        String lowerName = fileName.toLowerCase(Locale.ROOT);
        switch (GenerationSourceType.valueOf(sourceType)) {
            case COURSEWARE_MARKDOWN -> {
                if (lowerName.endsWith(".md")
                        || lowerName.endsWith(".markdown")
                        || "text/markdown".equalsIgnoreCase(mimeType)
                        || "text/x-markdown".equalsIgnoreCase(mimeType)
                        || "text/plain".equalsIgnoreCase(mimeType)) {
                    return;
                }
            }
            case GAME_SPEC_JSON, ANIMATION_SPEC_JSON, COURSEWARE_DECK_JSON -> {
                if (lowerName.endsWith(".json")
                        || "application/json".equalsIgnoreCase(mimeType)
                        || "text/json".equalsIgnoreCase(mimeType)
                        || "text/plain".equalsIgnoreCase(mimeType)) {
                    return;
                }
            }
            case GAME_HTML, ANIMATION_HTML -> {
                if (lowerName.endsWith(".html")
                        || lowerName.endsWith(".htm")
                        || "text/html".equalsIgnoreCase(mimeType)
                        || "application/xhtml+xml".equalsIgnoreCase(mimeType)
                        || "text/plain".equalsIgnoreCase(mimeType)) {
                    return;
                }
            }
            default -> throw new AppException(ErrorCode.VALIDATION_ERROR, "当前 sourceType 暂未开放上传: " + sourceType);
        }
        throw new AppException(ErrorCode.UNSUPPORTED_MEDIA_TYPE, "sourceType 与文件格式不匹配");
    }

    private void validateChecksum(String expectedChecksum, byte[] content) {
        if (expectedChecksum == null || expectedChecksum.isBlank()) {
            return;
        }
        String actualChecksum = md5Hex(content);
        if (!expectedChecksum.equalsIgnoreCase(actualChecksum)) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "checksum 校验失败");
        }
    }

    private String md5Hex(byte[] content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] md5 = digest.digest(content);
            StringBuilder builder = new StringBuilder();
            for (byte b : md5) {
                builder.append(String.format("%02x", b));
            }
            return builder.toString();
        } catch (Exception ex) {
            return "";
        }
    }

    private int nextAvailableVersion(String generationJobId) {
        int versionNo = 1;
        while (generationSourceRepository.countByJobAndVersion(generationJobId, versionNo) > 0) {
            versionNo++;
        }
        return versionNo;
    }

    private String buildGeneratedNote(AiGeneratedSourceDraft draft) {
        String summary = draft.resultSummary();
        if (draft.warnings() == null || draft.warnings().isEmpty()) {
            return summary;
        }
        String warningText = String.join("; ", draft.warnings());
        if (summary == null || summary.isBlank()) {
            return warningText;
        }
        return summary + " | " + warningText;
    }

    private String mergeNotes(String requestNote, String fallbackNote) {
        if (requestNote == null || requestNote.isBlank()) {
            return fallbackNote;
        }
        if (fallbackNote == null || fallbackNote.isBlank()) {
            return requestNote;
        }
        return requestNote + " | " + fallbackNote;
    }

    private boolean isHtmlFile(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return false;
        }
        String lowerName = fileName.toLowerCase(Locale.ROOT);
        return lowerName.endsWith(".html") || lowerName.endsWith(".htm");
    }

    private void dispatchAfterCommit(Runnable task) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            task.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                task.run();
            }
        });
    }

    private record ResolvedUploadPayload(String sourceType,
                                         String originalFileName,
                                         byte[] content,
                                         String mimeType,
                                         String note,
                                         MultipartFile file,
                                         DefaultGenerationSourceService.DefaultArtifact directArtifact) {
    }
}
