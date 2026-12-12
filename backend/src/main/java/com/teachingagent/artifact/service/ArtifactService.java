package com.teachingagent.artifact.service;

import com.teachingagent.artifact.dto.ArtifactVO;
import com.teachingagent.artifact.dto.PrimaryArtifactVO;
import com.teachingagent.artifact.entity.ArtifactEntity;
import com.teachingagent.artifact.enums.ArtifactStatus;
import com.teachingagent.artifact.enums.ArtifactType;
import com.teachingagent.artifact.repository.ArtifactRepository;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.common.pagination.PageInfo;
import com.teachingagent.common.pagination.PageResult;
import com.teachingagent.generation.service.GenerationJobService;
import com.teachingagent.infra.adapter.ObjectStorageAdapter;
import com.teachingagent.material.dto.AccessLinkVO;
import com.teachingagent.project.service.ProjectService;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ArtifactService {

    private final ArtifactRepository artifactRepository;
    private final ProjectService projectService;
    private final GenerationJobService generationJobService;
    private final ObjectStorageAdapter objectStorageAdapter;
    private final ArtifactDeliveryService artifactDeliveryService;

    public ArtifactService(ArtifactRepository artifactRepository,
                           ProjectService projectService,
                           GenerationJobService generationJobService,
                           ObjectStorageAdapter objectStorageAdapter,
                           ArtifactDeliveryService artifactDeliveryService) {
        this.artifactRepository = artifactRepository;
        this.projectService = projectService;
        this.generationJobService = generationJobService;
        this.objectStorageAdapter = objectStorageAdapter;
        this.artifactDeliveryService = artifactDeliveryService;
    }

    public PageResult<ArtifactVO> listByProject(String projectId, int page, int pageSize, String sortDirection,
                                                String artifactType, String generationJobId) {
        projectService.requireReadableProject(projectId);
        if (generationJobId != null && !generationJobId.isBlank()) {
            var job = generationJobService.getEntity(generationJobId);
            if (!projectId.equals(job.getProjectId())) {
                throw new AppException(ErrorCode.STATUS_CONFLICT, "generationJob 不属于当前 project");
            }
        }
        validateArtifactType(artifactType);
        String sort = normalizeSortDirection(sortDirection);
        List<ArtifactEntity> items = artifactRepository.listByProject(projectId, artifactType, generationJobId, sort, page, pageSize);
        long total = artifactRepository.countByProject(projectId, artifactType, generationJobId);
        return new PageResult<>(items.stream().map(this::toVO).toList(), PageInfo.of(page, pageSize, total));
    }

    public PageResult<ArtifactVO> listByGenerationJob(String generationJobId, int page, int pageSize) {
        var job = generationJobService.getEntity(generationJobId);
        projectService.requireReadableProject(job.getProjectId());
        List<ArtifactEntity> items = artifactRepository.listByGenerationJob(generationJobId, page, pageSize);
        long total = artifactRepository.countByGenerationJob(generationJobId);
        return new PageResult<>(items.stream().map(this::toVO).toList(), PageInfo.of(page, pageSize, total));
    }

    public ArtifactVO get(String artifactId) {
        return toVO(requireReadableArtifact(artifactId));
    }

    public AccessLinkVO getAccessLink(String artifactId) {
        ArtifactEntity entity = requireReadableArtifact(artifactId);
        if (!ArtifactStatus.READY.name().equals(entity.getStatus())) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "产物尚未生成完成");
        }
        ObjectStorageAdapter.SignedAccessLink link = objectStorageAdapter.signGetLink(entity.getStoragePath(), 1800);
        String provider = entity.getStorageProvider() == null ? objectStorageAdapter.provider() : entity.getStorageProvider();
        return new AccessLinkVO(link.url(), provider, link.method(), "PRESIGNED_URL", link.expiresAt(), link.expiresAt());
    }

    public ArtifactContent loadContent(String artifactId) {
        ArtifactEntity entity = requireReadableArtifact(artifactId);
        if (!ArtifactStatus.READY.name().equals(entity.getStatus())) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "产物尚未生成完成");
        }
        byte[] content = objectStorageAdapter.readObject(entity.getStoragePath());
        if (content == null || content.length == 0) {
            throw new AppException(ErrorCode.ARTIFACT_NOT_FOUND, "产物文件不存在或内容为空");
        }
        return new ArtifactContent(
                entity.getFileName(),
                entity.getMimeType(),
                content
        );
    }

    public PrimaryArtifactVO getPrimaryArtifact(String generationJobId) {
        var job = generationJobService.getEntity(generationJobId);
        projectService.requireReadableProject(job.getProjectId());
        return artifactDeliveryService.requirePrimaryArtifact(job);
    }

    public AccessLinkVO getPrimaryArtifactAccessLink(String generationJobId) {
        var job = generationJobService.getEntity(generationJobId);
        projectService.requireReadableProject(job.getProjectId());
        return artifactDeliveryService.getPrimaryAccessLink(job);
    }

    public ArtifactDeliveryService.ArtifactDownload downloadPrimaryArtifact(String generationJobId) {
        var job = generationJobService.getEntity(generationJobId);
        projectService.requireReadableProject(job.getProjectId());
        return artifactDeliveryService.loadPrimaryArtifact(job);
    }

    public ArtifactEntity getEntity(String artifactId) {
        return artifactRepository.findById(artifactId)
                .orElseThrow(() -> new AppException(ErrorCode.ARTIFACT_NOT_FOUND));
    }

    private ArtifactEntity requireReadableArtifact(String artifactId) {
        ArtifactEntity entity = getEntity(artifactId);
        projectService.requireReadableProject(entity.getProjectId());
        return entity;
    }

    private ArtifactVO toVO(ArtifactEntity entity) {
        return new ArtifactVO(
                entity.getId(),
                entity.getProjectId(),
                entity.getGenerationJobId(),
                entity.getArtifactType(),
                entity.getFileName(),
                entity.getMimeType(),
                entity.getFileSize(),
                entity.getVersionNo(),
                entity.getStorageProvider(),
                entity.getStorageKey(),
                entity.getStoragePath(),
                entity.getStatus(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getChecksum(),
                entity.getPreviewSupported()
        );
    }

    private void validateArtifactType(String artifactType) {
        if (artifactType == null || artifactType.isBlank()) {
            return;
        }
        try {
            ArtifactType.valueOf(artifactType);
        } catch (IllegalArgumentException ex) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "artifactType 取值非法: " + artifactType);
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

    public record ArtifactContent(String fileName, String mimeType, byte[] content) {
    }
}
