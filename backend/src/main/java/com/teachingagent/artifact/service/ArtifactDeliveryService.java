package com.teachingagent.artifact.service;

import com.teachingagent.artifact.repository.ArtifactRepository;
import com.teachingagent.artifact.dto.PrimaryArtifactVO;
import com.teachingagent.artifact.entity.ArtifactEntity;
import com.teachingagent.artifact.enums.ArtifactStatus;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.generation.entity.GenerationJobEntity;
import com.teachingagent.generation.enums.GenerationOutputType;
import com.teachingagent.infra.adapter.ObjectStorageAdapter;
import com.teachingagent.material.dto.AccessLinkVO;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Service
public class ArtifactDeliveryService {

    private static final int ACCESS_LINK_EXPIRE_SECONDS = 1800;
    private static final int PRIMARY_ARTIFACT_SCAN_LIMIT = 50;

    private final ArtifactRepository artifactRepository;
    private final ObjectStorageAdapter objectStorageAdapter;

    public ArtifactDeliveryService(ArtifactRepository artifactRepository,
                                   ObjectStorageAdapter objectStorageAdapter) {
        this.artifactRepository = artifactRepository;
        this.objectStorageAdapter = objectStorageAdapter;
    }

    public Optional<PrimaryArtifactVO> resolvePrimaryArtifact(GenerationJobEntity job) {
        rejectUnsupportedGeneration(job);
        return findPrimaryArtifactEntity(job).map(this::toPrimaryArtifactVO);
    }

    public PrimaryArtifactVO requirePrimaryArtifact(GenerationJobEntity job) {
        rejectUnsupportedGeneration(job);
        return resolvePrimaryArtifact(job)
                .orElseThrow(() -> new AppException(ErrorCode.ARTIFACT_NOT_FOUND, "当前生成任务尚未产出可交付主文件"));
    }

    public AccessLinkVO getPrimaryAccessLink(GenerationJobEntity job) {
        rejectUnsupportedGeneration(job);
        ArtifactEntity entity = requirePrimaryArtifactEntity(job);
        return buildAccessLink(entity);
    }

    public ArtifactDownload loadPrimaryArtifact(GenerationJobEntity job) {
        rejectUnsupportedGeneration(job);
        ArtifactEntity entity = requirePrimaryArtifactEntity(job);
        byte[] content = objectStorageAdapter.readObject(entity.getStoragePath());
        if (content == null || content.length == 0) {
            throw new AppException(ErrorCode.ARTIFACT_NOT_FOUND, "主产物文件不存在或内容为空");
        }
        return new ArtifactDownload(
                entity.getFileName(),
                entity.getMimeType(),
                content
        );
    }

    private ArtifactEntity requirePrimaryArtifactEntity(GenerationJobEntity job) {
        ArtifactEntity entity = findPrimaryArtifactEntity(job)
                .orElseThrow(() -> new AppException(ErrorCode.ARTIFACT_NOT_FOUND, "当前生成任务尚未产出可交付主文件"));
        if (!ArtifactStatus.READY.name().equals(entity.getStatus())) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "主产物尚未生成完成");
        }
        return entity;
    }

    private Optional<ArtifactEntity> findPrimaryArtifactEntity(GenerationJobEntity job) {
        List<ArtifactEntity> artifacts = artifactRepository.listByGenerationJob(job.getId(), 1, PRIMARY_ARTIFACT_SCAN_LIMIT);
        if (artifacts.isEmpty()) {
            return Optional.empty();
        }
        return artifacts.stream()
                .min(primaryArtifactComparator(job.getOutputType()));
    }

    private Comparator<ArtifactEntity> primaryArtifactComparator(String outputType) {
        return Comparator
                .comparingInt((ArtifactEntity entity) -> artifactPriority(outputType, entity.getArtifactType()))
                .thenComparing(ArtifactEntity::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(ArtifactEntity::getVersionNo, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(ArtifactEntity::getId, Comparator.nullsLast(Comparator.reverseOrder()));
    }

    private int artifactPriority(String outputType, String artifactType) {
        if (artifactType == null || artifactType.isBlank()) {
            return 999;
        }
        if (GenerationOutputType.COURSEWARE.name().equals(outputType)
                || GenerationOutputType.SLIDE_DECK.name().equals(outputType)) {
            return switch (artifactType) {
                case "COURSEWARE_PPTX", "PPTX" -> 0;
                case "COURSEWARE_PDF", "PDF" -> 1;
                case "COURSEWARE_HTML" -> 2;
                case "COURSEWARE_MARKDOWN", "MARKDOWN" -> 3;
                case "COURSEWARE_SVG_PAGES" -> 4;
                case "INTERMEDIATE_FILE" -> 90;
                default -> 200;
            };
        }
        if (GenerationOutputType.GAME.name().equals(outputType)
                || GenerationOutputType.ANIMATION.name().equals(outputType)) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Only slides can be generated.");
        }
        return switch (artifactType) {
            case "COURSEWARE_PPTX" -> 0;
            case "COURSEWARE_PDF", "PDF", "COURSEWARE_HTML" -> 1;
            case "COURSEWARE_MARKDOWN", "MARKDOWN" -> 2;
            case "COURSEWARE_SVG_PAGES" -> 3;
            case "INTERMEDIATE_FILE" -> 90;
            default -> 200;
        };
    }

    private void rejectUnsupportedGeneration(GenerationJobEntity job) {
        if (job == null) {
            return;
        }
        String outputType = job.getOutputType();
        if (GenerationOutputType.GAME.name().equals(outputType)
                || GenerationOutputType.ANIMATION.name().equals(outputType)) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Only slides can be generated.");
        }
    }

    private PrimaryArtifactVO toPrimaryArtifactVO(ArtifactEntity entity) {
        return new PrimaryArtifactVO(
                entity.getId(),
                entity.getArtifactType(),
                entity.getFileName(),
                entity.getMimeType(),
                entity.getFileSize(),
                entity.getStatus(),
                entity.getPreviewSupported(),
                ArtifactStatus.READY.name().equals(entity.getStatus()) ? buildAccessLink(entity) : null
        );
    }

    private AccessLinkVO buildAccessLink(ArtifactEntity entity) {
        ObjectStorageAdapter.SignedAccessLink link = objectStorageAdapter.signGetLink(entity.getStoragePath(), ACCESS_LINK_EXPIRE_SECONDS);
        String provider = entity.getStorageProvider() == null ? objectStorageAdapter.provider() : entity.getStorageProvider();
        OffsetDateTime expiresAt = link.expiresAt();
        return new AccessLinkVO(link.url(), provider, link.method(), "PRESIGNED_URL", expiresAt, expiresAt);
    }

    public record ArtifactDownload(String fileName, String mimeType, byte[] content) {
    }
}
