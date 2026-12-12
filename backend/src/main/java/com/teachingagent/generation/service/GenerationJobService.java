package com.teachingagent.generation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.teachingagent.artifact.service.ArtifactDeliveryService;
import com.teachingagent.auth.security.CurrentUser;
import com.teachingagent.auth.security.CurrentUserContext;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.common.pagination.PageInfo;
import com.teachingagent.common.pagination.PageResult;
import com.teachingagent.course.SemesterCourseService;
import com.teachingagent.generation.dto.GenerationJobCreateRequest;
import com.teachingagent.generation.dto.GenerationInputContext;
import com.teachingagent.generation.dto.GenerationJobUpdateRequest;
import com.teachingagent.generation.dto.GenerationJobVO;
import com.teachingagent.generation.dto.SourceSelectionResolutionResult;
import com.teachingagent.generation.entity.GenerationJobFragmentEntity;
import com.teachingagent.generation.entity.GenerationJobEntity;
import com.teachingagent.generation.enums.GenerationJobStatus;
import com.teachingagent.generation.enums.GenerationJobType;
import com.teachingagent.generation.enums.GenerationOutputType;
import com.teachingagent.generation.repository.GenerationJobFragmentRepository;
import com.teachingagent.generation.repository.GenerationJobRepository;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.preference.PreferenceService;
import com.teachingagent.project.entity.ProjectEntity;
import com.teachingagent.project.service.ProjectService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class GenerationJobService {

    private final GenerationJobRepository generationJobRepository;
    private final GenerationJobFragmentRepository generationJobFragmentRepository;
    private final ProjectService projectService;
    private final GenerationSourceSelectionResolver sourceSelectionResolver;
    private final GenerationInputAssembler generationInputAssembler;
    private final GenerationAiAsyncRunner generationAiAsyncRunner;
    private final TimeProvider timeProvider;
    private final ObjectMapper objectMapper;
    private final ArtifactDeliveryService artifactDeliveryService;
    private final SemesterCourseService semesterCourses;
    private final PreferenceService preferences;
    private final boolean createDisabled;
    private final String createDisabledMessage;

    public GenerationJobService(GenerationJobRepository generationJobRepository,
                                GenerationJobFragmentRepository generationJobFragmentRepository,
                                ProjectService projectService,
                                GenerationSourceSelectionResolver sourceSelectionResolver,
                                GenerationInputAssembler generationInputAssembler,
                                @Lazy GenerationAiAsyncRunner generationAiAsyncRunner,
                                TimeProvider timeProvider,
                                ObjectMapper objectMapper,
                                ArtifactDeliveryService artifactDeliveryService,
                                SemesterCourseService semesterCourses,
                                PreferenceService preferences,
                                @Value("${app.generation.create-disabled:false}") boolean createDisabled,
                                @Value("${app.generation.create-disabled-message:余额不足，暂时无法新建生成任务。已有生成记录仍可查看和预览。}") String createDisabledMessage) {
        this.generationJobRepository = generationJobRepository;
        this.generationJobFragmentRepository = generationJobFragmentRepository;
        this.projectService = projectService;
        this.sourceSelectionResolver = sourceSelectionResolver;
        this.generationInputAssembler = generationInputAssembler;
        this.generationAiAsyncRunner = generationAiAsyncRunner;
        this.timeProvider = timeProvider;
        this.objectMapper = objectMapper;
        this.artifactDeliveryService = artifactDeliveryService;
        this.semesterCourses = semesterCourses;
        this.preferences = preferences;
        this.createDisabled = createDisabled;
        this.createDisabledMessage = createDisabledMessage;
    }

    public PageResult<GenerationJobVO> list(String projectId, int page, int pageSize, String sortDirection,
                                            String status, String jobType, String outputType) {
        requireReadableProject(projectId);
        validateStatus(status);
        String normalizedJobType = normalizeListJobType(jobType, outputType);
        String normalizedOutputType = normalizeListOutputType(outputType, normalizedJobType);
        String sort = normalizeSortDirection(sortDirection);
        var items = generationJobRepository.list(projectId, status, normalizedJobType, normalizedOutputType, sort, page, pageSize)
                .stream()
                .map(this::toVO)
                .toList();
        long total = generationJobRepository.count(projectId, status, normalizedJobType, normalizedOutputType);
        return new PageResult<>(items, PageInfo.of(page, pageSize, total));
    }

    @Transactional
    public GenerationJobVO create(String projectId, GenerationJobCreateRequest request) {
        ProjectEntity project = requireWritableProject(projectId);
        CurrentUser currentUser = CurrentUserContext.get();
        if (currentUser == null) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        if (createDisabled) {
            throw new AppException(
                    ErrorCode.INSUFFICIENT_BALANCE,
                    "余额不足，暂时无法新建生成任务",
                    List.of(),
                    createDisabledMessage);
        }

        String outputType = normalizeOutputType(request.normalizedOutputType(), null);
        String jobType = normalizeJobType(null, outputType);

        if (generationJobRepository.countActiveJobs(projectId) >= 3) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "当前项目已有运行中的生成任务");
        }

        OffsetDateTime now = timeProvider.now();
        SourceSelectionResolutionResult resolutionResult = sourceSelectionResolver.resolve(project, request.sourceSelection());
        boolean autoSourceGeneration = shouldAutoGenerateSource(outputType, resolutionResult);
        if (autoSourceGeneration && GenerationOutputType.COURSEWARE.name().equals(outputType)) {
            request = semesterCourses.applyLessonOutline(projectId, request);
        }
        if (GenerationOutputType.COURSEWARE.name().equals(outputType)) {
            request = withTeacherPreferences(projectId, request);
        }
        GenerationJobEntity job = new GenerationJobEntity();
        job.setId("gj_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        job.setProjectId(projectId);
        job.setJobType(jobType);
        job.setTitle(request.title());
        job.setOutputType(outputType);
        job.setStatus(GenerationJobStatus.PENDING.name());
        job.setProgress(0);
        job.setArtifactCount(0);
        job.setResultSummary(autoSourceGeneration ? "pending-ai-source-generation" : "waiting-for-source");
        job.setContentProfile(writeJson(request.contentProfile()));
        job.setSourceSelection(writeJson(request.sourceSelection()));
        job.setRenderOptions(writeJson(request.renderOptions()));
        job.setCreatedBy(currentUser.id());
        job.setErrorMessage(null);
        job.setCreatedAt(now);
        job.setUpdatedAt(now);

        GenerationInputContext inputContext = generationInputAssembler.assemble(
                project,
                job,
                request.contentProfile(),
                request.renderOptions(),
                resolutionResult
        );
        job.setRequestPayload(buildRequestPayload(request, inputContext));

        generationJobRepository.save(job);
        persistSelectedFragments(job.getId(), resolutionResult.resolvedFragmentIds(), now);
        if (autoSourceGeneration) {
            dispatchAfterCommit(() -> generationAiAsyncRunner.runJob(job.getId()));
        }
        return toVO(job);
    }

    public GenerationJobVO get(String generationJobId) {
        return toVO(requireReadableJob(generationJobId));
    }

    @Transactional
    public GenerationJobVO update(String generationJobId, GenerationJobUpdateRequest request) {
        GenerationJobEntity entity = requireWritableJob(generationJobId);
        if (!GenerationJobStatus.CANCELED.name().equals(request.desiredStatus())) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "当前仅支持将生成任务更新为 CANCELED");
        }
        if (isTerminal(entity.getStatus())) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "当前任务状态不允许取消");
        }
        OffsetDateTime now = timeProvider.now();
        entity.setStatus(GenerationJobStatus.CANCELED.name());
        entity.setProgress(100);
        entity.setFinishedAt(now);
        entity.setResultSummary("canceled-before-render-complete");
        entity.setUpdatedAt(now);
        generationJobRepository.updateStatus(entity);
        return toVO(entity);
    }

    public GenerationJobEntity getEntity(String generationJobId) {
        return generationJobRepository.findById(generationJobId)
                .orElseThrow(() -> new AppException(ErrorCode.GENERATION_JOB_NOT_FOUND));
    }

    ProjectEntity requireReadableProject(String projectId) {
        return projectService.requireReadableProject(projectId);
    }

    ProjectEntity requireWritableProject(String projectId) {
        return projectService.requireWritableProject(projectId);
    }

    GenerationJobEntity requireReadableJob(String generationJobId) {
        GenerationJobEntity entity = getEntity(generationJobId);
        requireReadableProject(entity.getProjectId());
        return entity;
    }

    GenerationJobEntity requireWritableJob(String generationJobId) {
        GenerationJobEntity entity = getEntity(generationJobId);
        requireWritableProject(entity.getProjectId());
        return entity;
    }

    private GenerationJobVO toVO(GenerationJobEntity entity) {
        return new GenerationJobVO(
                entity.getId(),
                entity.getProjectId(),
                entity.getJobType(),
                entity.getTitle(),
                entity.getOutputType(),
                entity.getStatus(),
                entity.getProgress(),
                entity.getArtifactCount(),
                entity.getRequestPayload(),
                entity.getResultSummary(),
                entity.getCreatedBy(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getStartedAt(),
                entity.getFinishedAt(),
                readJson(entity.getContentProfile()),
                readJson(entity.getSourceSelection()),
                extractSelectionSummary(entity.getRequestPayload()),
                readJson(entity.getRenderOptions()),
                entity.getErrorMessage(),
                artifactDeliveryService.resolvePrimaryArtifact(entity).orElse(null)
        );
    }

    private String normalizeJobType(String jobType, String outputType) {
        if (jobType != null && !jobType.isBlank()) {
            try {
                String normalized = GenerationJobType.valueOf(jobType).name();
                rejectUnsupportedGeneration(normalized);
                return normalized;
            } catch (IllegalArgumentException ex) {
                throw new AppException(ErrorCode.VALIDATION_ERROR, "jobType 取值非法: " + jobType);
            }
        }
        if (GenerationOutputType.COURSEWARE.name().equals(outputType) || GenerationOutputType.SLIDE_DECK.name().equals(outputType)) {
            return GenerationJobType.SLIDE_DECK.name();
        }
        rejectUnsupportedGeneration(outputType);
        throw new AppException(ErrorCode.VALIDATION_ERROR, "outputType 取值非法: " + outputType);
    }

    private String normalizeOutputType(String outputType, String jobType) {
        if (outputType != null && !outputType.isBlank()) {
            if (GenerationOutputType.COURSEWARE.name().equals(outputType) || GenerationOutputType.SLIDE_DECK.name().equals(outputType)) {
                return GenerationOutputType.COURSEWARE.name();
            }
            rejectUnsupportedGeneration(outputType);
            throw new AppException(ErrorCode.VALIDATION_ERROR, "outputType 取值非法: " + outputType);
        }
        if (GenerationJobType.SLIDE_DECK.name().equals(jobType)) {
            return GenerationOutputType.COURSEWARE.name();
        }
        rejectUnsupportedGeneration(jobType);
        throw new AppException(ErrorCode.VALIDATION_ERROR, "outputType 不能为空");
    }

    private String normalizeListJobType(String jobType, String outputType) {
        if ((jobType == null || jobType.isBlank()) && (outputType == null || outputType.isBlank())) {
            return null;
        }
        return normalizeJobType(jobType, outputType);
    }

    private String normalizeListOutputType(String outputType, String jobType) {
        if (outputType == null || outputType.isBlank()) {
            return null;
        }
        return normalizeOutputType(outputType, jobType == null ? GenerationJobType.SLIDE_DECK.name() : jobType);
    }

    private void validateStatus(String status) {
        if (status == null || status.isBlank()) {
            return;
        }
        try {
            GenerationJobStatus.valueOf(status);
        } catch (Exception ex) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "status 取值非法: " + status);
        }
    }

    private boolean isTerminal(String status) {
        return GenerationJobStatus.SUCCEEDED.name().equals(status)
                || GenerationJobStatus.FAILED.name().equals(status)
                || GenerationJobStatus.CANCELED.name().equals(status);
    }

    private boolean shouldAutoGenerateSource(String outputType, SourceSelectionResolutionResult resolutionResult) {
        if (resolutionResult == null || resolutionResult.uploadMode()) {
            return false;
        }
        rejectUnsupportedGeneration(outputType);
        if (GenerationOutputType.COURSEWARE.name().equals(outputType)) {
            return true;
        }
        if (!hasSelectionContext(resolutionResult)) {
            return false;
        }
        throw new AppException(
                ErrorCode.VALIDATION_ERROR,
                "非上传型 sourceSelection 当前仅支持 COURSEWARE；其他 outputType 请先上传 generation source"
        );
    }

    private boolean hasSelectionContext(SourceSelectionResolutionResult resolutionResult) {
        if (resolutionResult == null) {
            return false;
        }
        return !resolutionResult.selectedMaterials().isEmpty()
                || !resolutionResult.selectedFragments().isEmpty()
                || !resolutionResult.selectedTranscriptSegmentIds().isEmpty();
    }

    private void rejectUnsupportedGeneration(String value) {
        if ("GAME".equals(value) || "ANIMATION".equals(value)) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Only slides can be generated.");
        }
    }

    private String normalizeSortDirection(String sortDirection) {
        if ("ASC".equalsIgnoreCase(sortDirection)) {
            return "ASC";
        }
        if ("DESC".equalsIgnoreCase(sortDirection) || sortDirection == null || sortDirection.isBlank()) {
            return "DESC";
        }
        throw new AppException(ErrorCode.VALIDATION_ERROR, "sortDirection 仅支持 ASC 或 DESC");
    }

    private String buildRequestPayload(GenerationJobCreateRequest request, GenerationInputContext inputContext) {
        ObjectNode payload = objectMapper.createObjectNode();
        payload.put("title", request.title());
        payload.put("outputType", request.outputType());
        payload.set("contentProfile", request.contentProfile());
        if (request.sourceSelection() != null) {
            payload.set("sourceSelection", request.sourceSelection());
        }
        payload.set("selectionSummary", objectMapper.valueToTree(inputContext.selectionSummary()));
        if (request.renderOptions() != null) {
            payload.set("renderOptions", request.renderOptions());
        }
        return writeJson(payload);
    }

    private void persistSelectedFragments(String generationJobId, List<String> fragmentIds, OffsetDateTime now) {
        generationJobFragmentRepository.deleteByGenerationJobId(generationJobId);
        for (int i = 0; i < fragmentIds.size(); i++) {
            GenerationJobFragmentEntity entity = new GenerationJobFragmentEntity();
            entity.setId("gjf_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
            entity.setGenerationJobId(generationJobId);
            entity.setFragmentId(fragmentIds.get(i));
            entity.setSequenceNo(i + 1);
            entity.setCreatedAt(now);
            generationJobFragmentRepository.save(entity);
        }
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

    /** Adds the teacher's saved preferences to the job snapshot, so the prompts and the task page see them. */
    private GenerationJobCreateRequest withTeacherPreferences(String projectId, GenerationJobCreateRequest request) {
        var saved = preferences.forPrompt(projectId);
        if (saved.isEmpty() || request.contentProfile() == null || !request.contentProfile().isObject()) {
            return request;
        }
        ObjectNode profile = ((ObjectNode) request.contentProfile()).deepCopy();
        profile.set("teacherPreferences", saved);
        return new GenerationJobCreateRequest(request.title(), request.outputType(), profile,
                request.sourceSelection(), request.renderOptions());
    }

    private String writeJson(JsonNode node) {
        try {
            return node == null ? null : objectMapper.writeValueAsString(node);
        } catch (Exception ex) {
            return null;
        }
    }

    private JsonNode readJson(String json) {
        try {
            return json == null ? null : objectMapper.readTree(json);
        } catch (Exception ex) {
            return null;
        }
    }

    private JsonNode extractSelectionSummary(String requestPayload) {
        JsonNode payload = readJson(requestPayload);
        if (payload == null || !payload.has("selectionSummary")) {
            return null;
        }
        return payload.get("selectionSummary");
    }
}
