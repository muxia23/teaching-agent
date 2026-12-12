package com.teachingagent.material.service;

import com.teachingagent.auth.security.CurrentUser;
import com.teachingagent.auth.security.CurrentUserContext;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.common.pagination.PageInfo;
import com.teachingagent.common.pagination.PageResult;
import com.teachingagent.common.util.TagCodec;
import com.teachingagent.infra.adapter.ObjectStorageAdapter;
import com.teachingagent.infra.adapter.TikaAdapter;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.material.dto.AccessLinkVO;
import com.teachingagent.material.dto.MaterialCreateRequest;
import com.teachingagent.material.dto.MaterialTechnicalMetaVO;
import com.teachingagent.material.dto.MaterialUpdateRequest;
import com.teachingagent.material.dto.MaterialVO;
import com.teachingagent.material.entity.MaterialEntity;
import com.teachingagent.material.entity.MaterialUploadRecordEntity;
import com.teachingagent.material.enums.FileType;
import com.teachingagent.material.enums.MaterialParseStatus;
import com.teachingagent.material.enums.MaterialUploadStatus;
import com.teachingagent.material.repository.MaterialRepository;
import com.teachingagent.material.repository.MaterialUploadRecordRepository;
import com.teachingagent.project.service.ProjectMetricsSyncService;
import com.teachingagent.project.service.ProjectService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class MaterialService {

    private static final long MAX_FILE_SIZE_BYTES = 100L * 1024L * 1024L;

    private final MaterialRepository materialRepository;
    private final MaterialUploadRecordRepository uploadRecordRepository;
    private final ProjectService projectService;
    private final ProjectMetricsSyncService projectMetricsSyncService;
    private final ObjectStorageAdapter objectStorageAdapter;
    private final TikaAdapter tikaAdapter;
    private final TimeProvider timeProvider;

    public MaterialService(MaterialRepository materialRepository,
                           MaterialUploadRecordRepository uploadRecordRepository,
                           ProjectService projectService,
                           ProjectMetricsSyncService projectMetricsSyncService,
                           ObjectStorageAdapter objectStorageAdapter,
                           TikaAdapter tikaAdapter,
                           TimeProvider timeProvider) {
        this.materialRepository = materialRepository;
        this.uploadRecordRepository = uploadRecordRepository;
        this.projectService = projectService;
        this.projectMetricsSyncService = projectMetricsSyncService;
        this.objectStorageAdapter = objectStorageAdapter;
        this.tikaAdapter = tikaAdapter;
        this.timeProvider = timeProvider;
    }

    public PageResult<MaterialVO> listByProject(String projectId, int page, int pageSize, String sortDirection,
                                                String keyword, String fileType, String parseStatus) {
        projectService.requireReadableProject(projectId);
        validateFileType(fileType, "fileType");
        validateParseStatus(parseStatus);
        String sort = normalizeSortDirection(sortDirection);
        List<MaterialEntity> list = materialRepository.listByProject(projectId, keyword, fileType, parseStatus, sort, page, pageSize);
        long total = materialRepository.countByProject(projectId, keyword, fileType, parseStatus);
        return new PageResult<>(list.stream().map(this::toVO).toList(), PageInfo.of(page, pageSize, total));
    }

    @Transactional
    public MaterialVO create(String projectId, MaterialCreateRequest request) {
        projectService.requireWritableProject(projectId);
        validateSourceType(request.normalizedSourceType());
        CurrentUser currentUser = CurrentUserContext.get();
        if (currentUser == null) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }

        MultipartFile file = request.file();
        if (file == null || file.isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "上传文件不能为空");
        }

        String originalName = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().trim();
        if (originalName.isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "fileName 不能为空");
        }
        if (file.getSize() <= 0) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "fileSize 必须大于 0");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "fileSize 超过限制");
        }

        OffsetDateTime now = timeProvider.now();
        String materialId = "mat_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String mimeType = requestMimeType(file, originalName);
        validateMimeType(mimeType);

        FileType inferredType = inferFileType(originalName, mimeType);
        FileType materialType = resolveMaterialType(request.materialType(), inferredType);
        String title = request.title() == null || request.title().isBlank() ? originalName : request.title().trim();

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "读取上传文件失败");
        }

        String storageKey = "projects/" + projectId + "/materials/" + materialId + "/" + sanitizeFileName(originalName);
        ObjectStorageAdapter.StoredObject stored = objectStorageAdapter.upload(storageKey, bytes, mimeType);

        MaterialEntity entity = new MaterialEntity();
        entity.setId(materialId);
        entity.setProjectId(projectId);
        entity.setUploadedBy(currentUser.id());
        entity.setMaterialType(materialType.name());
        entity.setFileName(originalName);
        entity.setTitle(title);
        entity.setOriginalFileName(originalName);
        entity.setFileType(inferredType.name());
        entity.setMimeType(mimeType);
        entity.setFileSize(file.getSize());
        entity.setLanguage(request.language());
        entity.setParseStatus(MaterialParseStatus.UPLOADED.name());
        entity.setUploadStatus(MaterialUploadStatus.UPLOADED.name());
        entity.setStorageProvider(objectStorageAdapter.provider());
        entity.setStorageKey(storageKey);
        entity.setStoragePath(stored.storagePath());
        entity.setVersionLabel(request.versionLabel());
        entity.setTags(TagCodec.encode(request.tags()));
        entity.setDescription(request.description());
        entity.setChecksum(stored.checksum());
        entity.setDetectedLanguage(request.language());
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        entity.setDeleted(false);
        materialRepository.save(entity);

        MaterialUploadRecordEntity record = new MaterialUploadRecordEntity();
        record.setId("ulr_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        record.setMaterialId(materialId);
        record.setProjectId(projectId);
        record.setOriginalFileName(originalName);
        record.setMimeType(mimeType);
        record.setFileSize(file.getSize());
        record.setUploadStatus(MaterialUploadStatus.UPLOADED.name());
        record.setCreatedAt(now);
        record.setUpdatedAt(now);
        uploadRecordRepository.save(record);
        projectMetricsSyncService.refresh(projectId);

        return toVO(entity);
    }

    public MaterialVO get(String materialId) {
        return toVO(requireReadableEntity(materialId));
    }

    @Transactional
    public MaterialVO update(String materialId, MaterialUpdateRequest request) {
        requireWritableEntity(materialId);
        if (request.isEmptyPatch()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "至少提供一个待更新字段");
        }
        MaterialEntity patch = new MaterialEntity();
        patch.setId(materialId);
        patch.setTitle(request.title());
        patch.setDescription(request.description());
        patch.setLanguage(request.language());
        patch.setVersionLabel(request.versionLabel());
        patch.setTags(request.tags() == null ? null : TagCodec.encode(request.tags()));
        patch.setUpdatedAt(timeProvider.now());
        materialRepository.update(patch);
        return get(materialId);
    }

    @Transactional
    public void delete(String materialId) {
        MaterialEntity entity = requireWritableEntity(materialId);
        if (MaterialParseStatus.isProcessing(entity.getParseStatus())) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "资料存在运行中的解析任务，无法删除");
        }
        materialRepository.delete(materialId, timeProvider.now());
        projectMetricsSyncService.refresh(entity.getProjectId());
    }

    public AccessLinkVO getAccessLink(String materialId) {
        MaterialEntity entity = requireReadableEntity(materialId);
        if (!MaterialUploadStatus.UPLOADED.name().equals(entity.getUploadStatus())
                && !MaterialUploadStatus.STORED.name().equals(entity.getUploadStatus())) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "资料尚未完成上传，暂不可获取访问链接");
        }
        if (entity.getStoragePath() == null || entity.getStoragePath().isBlank()) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "资料存储路径不存在");
        }
        ObjectStorageAdapter.SignedAccessLink link = objectStorageAdapter.signGetLink(entity.getStoragePath(), 1800);
        return new AccessLinkVO(
                link.url(),
                entity.getStorageProvider() == null ? objectStorageAdapter.provider() : entity.getStorageProvider(),
                link.method(),
                "PRESIGNED_URL",
                link.expiresAt(),
                link.expiresAt()
        );
    }

    public MaterialEntity getEntity(String materialId) {
        return materialRepository.findById(materialId).orElseThrow(() -> new AppException(ErrorCode.MATERIAL_NOT_FOUND));
    }

    private MaterialEntity requireReadableEntity(String materialId) {
        MaterialEntity entity = getEntity(materialId);
        projectService.requireReadableProject(entity.getProjectId());
        return entity;
    }

    private MaterialEntity requireWritableEntity(String materialId) {
        MaterialEntity entity = getEntity(materialId);
        projectService.requireWritableProject(entity.getProjectId());
        return entity;
    }

    private MaterialVO toVO(MaterialEntity entity) {
        return new MaterialVO(
                entity.getId(),
                entity.getProjectId(),
                entity.getUploadedBy(),
                entity.getMaterialType(),
                entity.getFileName(),
                entity.getTitle(),
                entity.getOriginalFileName(),
                entity.getFileType(),
                entity.getMimeType(),
                entity.getFileSize(),
                entity.getUploadStatus(),
                entity.getLanguage(),
                MaterialParseStatus.toContractValue(entity.getParseStatus()),
                entity.getStorageProvider(),
                entity.getStorageKey(),
                entity.getStoragePath(),
                entity.getVersionLabel(),
                TagCodec.decode(entity.getTags()),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getDescription(),
                entity.getLatestParseJobId(),
                entity.getLatestParsedAt(),
                new MaterialTechnicalMetaVO(entity.getChecksum(), entity.getPageCount(), entity.getSlideCount(),
                        entity.getDurationSeconds(), entity.getDetectedLanguage())
        );
    }

    private String requestMimeType(MultipartFile file, String originalName) {
        String contentType = file.getContentType();
        if (contentType != null && !contentType.isBlank()) {
            return contentType;
        }
        try {
            return tikaAdapter.detectMimeType(file.getBytes(), originalName);
        } catch (IOException ex) {
            return "application/octet-stream";
        }
    }

    private void validateMimeType(String mimeType) {
        if (mimeType == null || mimeType.isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "mimeType 不能为空");
        }
        if (!mimeType.contains("/")) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "mimeType 格式非法");
        }
    }

    private FileType inferFileType(String originalName, String mimeType) {
        String lower = originalName.toLowerCase();
        if (lower.endsWith(".pdf") || mimeType.contains("pdf")) {
            return FileType.PDF;
        }
        if (lower.endsWith(".docx")) {
            return FileType.DOCX;
        }
        if (lower.endsWith(".pptx")) {
            return FileType.PPTX;
        }
        if (mimeType.startsWith("image/")) {
            return FileType.IMAGE;
        }
        if (mimeType.startsWith("audio/")) {
            return FileType.AUDIO;
        }
        if (mimeType.startsWith("video/")) {
            return FileType.VIDEO;
        }
        return FileType.PDF;
    }

    private FileType resolveMaterialType(String rawMaterialType, FileType fallback) {
        if (rawMaterialType == null || rawMaterialType.isBlank()) {
            return fallback;
        }
        validateFileType(rawMaterialType, "materialType");
        return FileType.valueOf(rawMaterialType);
    }

    private void validateSourceType(String sourceType) {
        if (!"UPLOAD".equalsIgnoreCase(sourceType)) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "sourceType 仅支持 UPLOAD");
        }
    }

    private void validateFileType(String fileType, String fieldName) {
        if (fileType == null || fileType.isBlank()) {
            return;
        }
        try {
            FileType.valueOf(fileType);
        } catch (IllegalArgumentException ex) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, fieldName + " 取值非法: " + fileType);
        }
    }

    private void validateParseStatus(String parseStatus) {
        if (parseStatus == null || parseStatus.isBlank()) {
            return;
        }
        try {
            MaterialParseStatus.valueOf(parseStatus);
        } catch (IllegalArgumentException ex) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "parseStatus 取值非法: " + parseStatus);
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

    private String sanitizeFileName(String fileName) {
        return fileName.replaceAll("[^A-Za-z0-9._-]", "_");
    }
}
