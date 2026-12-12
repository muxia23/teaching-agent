package com.teachingagent.parse.service;

import com.teachingagent.auth.security.CurrentUser;
import com.teachingagent.auth.security.CurrentUserContext;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.common.pagination.PageInfo;
import com.teachingagent.common.pagination.PageResult;
import com.teachingagent.infra.cache.ParseJobStateStore;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.material.entity.MaterialEntity;
import com.teachingagent.material.enums.MaterialParseStatus;
import com.teachingagent.material.enums.MaterialUploadStatus;
import com.teachingagent.material.repository.MaterialRepository;
import com.teachingagent.parse.dto.ParseJobCreateRequest;
import com.teachingagent.parse.dto.ParseJobResultSummaryVO;
import com.teachingagent.parse.dto.ParseJobUpdateRequest;
import com.teachingagent.parse.dto.ParseJobVO;
import com.teachingagent.parse.entity.ParseJobEntity;
import com.teachingagent.parse.enums.ParseJobStatus;
import com.teachingagent.parse.enums.ParseMode;
import com.teachingagent.parse.repository.ParseJobRepository;
import com.teachingagent.project.service.ProjectMetricsSyncService;
import com.teachingagent.project.service.ProjectService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@Service
public class ParseJobService {

    private final ParseJobRepository parseJobRepository;
    private final ProjectService projectService;
    private final MaterialRepository materialRepository;
    private final ParseJobStateStore parseJobStateStore;
    private final ParseJobAsyncRunner parseJobAsyncRunner;
    private final ProjectMetricsSyncService projectMetricsSyncService;
    private final TimeProvider timeProvider;

    public ParseJobService(ParseJobRepository parseJobRepository,
                           ProjectService projectService,
                           MaterialRepository materialRepository,
                           ParseJobStateStore parseJobStateStore,
                           ParseJobAsyncRunner parseJobAsyncRunner,
                           ProjectMetricsSyncService projectMetricsSyncService,
                           TimeProvider timeProvider) {
        this.parseJobRepository = parseJobRepository;
        this.projectService = projectService;
        this.materialRepository = materialRepository;
        this.parseJobStateStore = parseJobStateStore;
        this.parseJobAsyncRunner = parseJobAsyncRunner;
        this.projectMetricsSyncService = projectMetricsSyncService;
        this.timeProvider = timeProvider;
    }

    public PageResult<ParseJobVO> list(String projectId, int page, int pageSize, String sortDirection,
                                       String status, String materialId) {
        projectService.requireReadableProject(projectId);
        validateStatus(status, false);
        String sort = normalizeSortDirection(sortDirection);
        List<ParseJobEntity> items = parseJobRepository.list(projectId, status, materialId, sort, page, pageSize);
        long total = parseJobRepository.count(projectId, status, materialId);
        return new PageResult<>(items.stream().map(this::toVO).toList(), PageInfo.of(page, pageSize, total));
    }

    @Transactional
    public ParseJobVO create(String projectId, ParseJobCreateRequest request) {
        projectService.requireWritableProject(projectId);
        CurrentUser currentUser = CurrentUserContext.get();
        if (currentUser == null) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        if (request.materialIds() == null || request.materialIds().isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "materialIds 不能为空");
        }

        List<MaterialEntity> materials = request.materialIds().stream().map(materialId -> {
            MaterialEntity material = materialRepository.findById(materialId)
                    .orElseThrow(() -> new AppException(ErrorCode.MATERIAL_NOT_FOUND));
            if (!projectId.equals(material.getProjectId())) {
                throw new AppException(ErrorCode.STATUS_CONFLICT, "material 不属于当前 project");
            }
            validateMaterialCanParse(material);
            return material;
        }).toList();

        OffsetDateTime now = timeProvider.now();
        String parseJobId = "pj_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String jobType = validateJobType(request.jobType());

        ParseJobEntity entity = new ParseJobEntity();
        entity.setId(parseJobId);
        entity.setProjectId(projectId);
        entity.setMaterialId(materials.get(0).getId());
        entity.setMaterialIds(String.join(",", request.materialIds()));
        entity.setJobType(jobType);
        entity.setParseMode(parseModeOrDefault(request.parseMode()));
        entity.setStatus(ParseJobStatus.PENDING.name());
        entity.setProgress(0);
        entity.setStage("PENDING");
        entity.setCreatedBy(currentUser.id());
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        entity.setTotalMaterials(request.materialIds().size());
        entity.setSucceededMaterials(0);
        entity.setFailedMaterials(0);
        entity.setTotalFragments(0);
        entity.setTotalCharacters(0);
        entity.setResultSummary("mock-pending");
        parseJobRepository.save(entity);
        parseJobStateStore.saveStage(entity.getId(), entity.getStage());

        for (MaterialEntity material : materials) {
            MaterialEntity patch = new MaterialEntity();
            patch.setId(material.getId());
            patch.setParseStatus(MaterialParseStatus.PARSING.name());
            patch.setLatestParseJobId(parseJobId);
            patch.setUpdatedAt(now);
            materialRepository.update(patch);
        }

        boolean mockFail = request.options() != null && Boolean.TRUE.equals(request.options().mockFail());
        projectMetricsSyncService.refresh(projectId);
        dispatchAfterCommit(() -> parseJobAsyncRunner.runJob(parseJobId, materials, mockFail));

        return toVO(entity);
    }

    public ParseJobVO get(String parseJobId) {
        return toVO(requireReadableJob(parseJobId));
    }

    @Transactional
    public ParseJobVO update(String parseJobId, ParseJobUpdateRequest request) {
        ParseJobEntity entity = requireWritableJob(parseJobId);
        validateStatus(request.desiredStatus(), true);
        if (!ParseJobStatus.CANCELED.name().equals(request.desiredStatus())) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "第一阶段仅支持将解析任务更新为 CANCELED");
        }
        if (isTerminal(entity.getStatus())) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "当前任务状态不允许更新");
        }
        entity.setStatus(ParseJobStatus.CANCELED.name());
        entity.setProgress(100);
        entity.setStage("CANCELED_BY_USER");
        entity.setFinishedAt(timeProvider.now());
        entity.setUpdatedAt(timeProvider.now());
        entity.setResultSummary("mock-canceled");
        parseJobRepository.update(entity);
        parseJobStateStore.saveStage(entity.getId(), entity.getStage());

        List<String> materialIds = Arrays.stream(entity.getMaterialIds().split(",")).filter(s -> !s.isBlank()).toList();
        for (String materialId : materialIds) {
            MaterialEntity patch = new MaterialEntity();
            patch.setId(materialId);
            patch.setParseStatus(MaterialParseStatus.UPLOADED.name());
            patch.setUpdatedAt(timeProvider.now());
            materialRepository.update(patch);
        }
        projectMetricsSyncService.refresh(entity.getProjectId());

        return toVO(entity);
    }

    public ParseJobEntity getEntity(String parseJobId) {
        return parseJobRepository.findById(parseJobId).orElseThrow(() -> new AppException(ErrorCode.PARSE_JOB_NOT_FOUND));
    }

    private ParseJobEntity requireReadableJob(String parseJobId) {
        ParseJobEntity entity = getEntity(parseJobId);
        projectService.requireReadableProject(entity.getProjectId());
        return entity;
    }

    private ParseJobEntity requireWritableJob(String parseJobId) {
        ParseJobEntity entity = getEntity(parseJobId);
        projectService.requireWritableProject(entity.getProjectId());
        return entity;
    }

    private ParseJobVO toVO(ParseJobEntity entity) {
        String stage = parseJobStateStore.getStage(entity.getId()).orElse(entity.getStage());
        List<String> materialIds = entity.getMaterialIds() == null
                ? List.of()
                : Arrays.stream(entity.getMaterialIds().split(",")).filter(s -> !s.isBlank()).toList();
        return new ParseJobVO(
                entity.getId(),
                entity.getProjectId(),
                entity.getMaterialId(),
                materialIds,
                entity.getJobType(),
                entity.getParseMode(),
                entity.getStatus(),
                entity.getProgress(),
                stage,
                entity.getCreatedBy(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getStartedAt(),
                entity.getFinishedAt(),
                entity.getErrorMessage(),
                entity.getResultSummary(),
                new ParseJobResultSummaryVO(
                        entity.getTotalMaterials(),
                        entity.getSucceededMaterials(),
                        entity.getFailedMaterials(),
                        entity.getTotalFragments(),
                        entity.getTotalCharacters()
                )
        );
    }

    private void validateMaterialCanParse(MaterialEntity material) {
        if (!MaterialUploadStatus.UPLOADED.name().equals(material.getUploadStatus())
                && !MaterialUploadStatus.STORED.name().equals(material.getUploadStatus())) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "material 未完成上传，不能创建解析任务");
        }
        if (MaterialParseStatus.isProcessing(material.getParseStatus())) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "material 正在解析中，不能重复创建任务");
        }
    }

    private void validateStatus(String status, boolean allowBlank) {
        if (status == null || status.isBlank()) {
            if (allowBlank) {
                throw new AppException(ErrorCode.VALIDATION_ERROR, "desiredStatus 不能为空");
            }
            return;
        }
        try {
            ParseJobStatus.valueOf(status);
        } catch (IllegalArgumentException ex) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "status 取值非法: " + status);
        }
    }

    private boolean isTerminal(String status) {
        return ParseJobStatus.SUCCEEDED.name().equals(status)
                || ParseJobStatus.FAILED.name().equals(status)
                || ParseJobStatus.PARTIAL_SUCCESS.name().equals(status)
                || ParseJobStatus.CANCELED.name().equals(status);
    }

    private String parseModeOrDefault(String parseMode) {
        if (parseMode == null || parseMode.isBlank()) {
            return ParseMode.AUTO.name();
        }
        try {
            return ParseMode.valueOf(parseMode).name();
        } catch (IllegalArgumentException ex) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "不支持的 parseMode: " + parseMode);
        }
    }

    private String validateJobType(String jobType) {
        String effective = (jobType == null || jobType.isBlank()) ? "MATERIAL_PARSE" : jobType;
        if (!"MATERIAL_PARSE".equals(effective)) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "jobType 仅支持 MATERIAL_PARSE");
        }
        return effective;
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
}
