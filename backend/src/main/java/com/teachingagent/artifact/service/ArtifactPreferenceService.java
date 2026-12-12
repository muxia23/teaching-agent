package com.teachingagent.artifact.service;

import com.teachingagent.artifact.dto.VersionPreferenceRequest;
import com.teachingagent.artifact.dto.VersionPreferenceVO;
import com.teachingagent.artifact.entity.ArtifactEntity;
import com.teachingagent.artifact.entity.ArtifactPreferenceEntity;
import com.teachingagent.artifact.enums.ArtifactStatus;
import com.teachingagent.artifact.repository.ArtifactPreferenceRepository;
import com.teachingagent.artifact.repository.ArtifactRepository;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.project.service.ProjectService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Service
public class ArtifactPreferenceService {

    public static final String COURSEWARE = "COURSEWARE";

    private static final Set<String> FAMILIES = Set.of(COURSEWARE);

    private final ArtifactPreferenceRepository preferenceRepository;
    private final ArtifactRepository artifactRepository;
    private final ProjectService projectService;
    private final TimeProvider timeProvider;

    public ArtifactPreferenceService(ArtifactPreferenceRepository preferenceRepository,
                                     ArtifactRepository artifactRepository,
                                     ProjectService projectService,
                                     TimeProvider timeProvider) {
        this.preferenceRepository = preferenceRepository;
        this.artifactRepository = artifactRepository;
        this.projectService = projectService;
        this.timeProvider = timeProvider;
    }

    public List<VersionPreferenceVO> list(String projectId) {
        projectService.requireReadableProject(projectId);
        List<VersionPreferenceVO> items = new ArrayList<>();
        for (ArtifactPreferenceEntity preference : preferenceRepository.listByProject(projectId)) {
            artifactRepository.findById(preference.getArtifactId())
                    .filter(artifact -> projectId.equals(artifact.getProjectId()))
                    .filter(artifact -> ArtifactStatus.READY.name().equals(artifact.getStatus()))
                    .filter(artifact -> preference.getFamily().equals(familyOfType(artifact.getArtifactType())))
                    .ifPresent(artifact -> items.add(toVo(preference, artifact)));
        }
        return List.copyOf(items);
    }

    @Transactional
    public VersionPreferenceVO save(String projectId, VersionPreferenceRequest request) {
        projectService.requireWritableProject(projectId);
        if (request == null || request.family() == null || request.family().isBlank()
                || request.artifactId() == null || request.artifactId().isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Choose a file to use as the main version.");
        }
        if (!FAMILIES.contains(request.family())) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Choose a slides version.");
        }
        ArtifactEntity artifact = requireReadyMatch(projectId, request.family(), request.artifactId());
        remember(projectId, request.family(), artifact.getId());
        return new VersionPreferenceVO(request.family(), artifact.getId(), artifact.getVersionNo());
    }

    @Transactional
    public void remember(String projectId, String family, String artifactId) {
        ArtifactPreferenceEntity entity = new ArtifactPreferenceEntity();
        entity.setProjectId(projectId);
        entity.setFamily(family);
        entity.setArtifactId(artifactId);
        entity.setUpdatedAt(timeProvider.now());
        preferenceRepository.save(entity);
    }

    private ArtifactEntity requireReadyMatch(String projectId, String family, String artifactId) {
        ArtifactEntity artifact = artifactRepository.findById(artifactId)
                .orElseThrow(() -> new AppException(ErrorCode.ARTIFACT_NOT_FOUND));
        if (!projectId.equals(artifact.getProjectId())) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "This file belongs to another lesson.");
        }
        if (!ArtifactStatus.READY.name().equals(artifact.getStatus())) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "The export is not ready.");
        }
        if (!family.equals(familyOfType(artifact.getArtifactType()))) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "This file cannot be the main version.");
        }
        return artifact;
    }

    private VersionPreferenceVO toVo(ArtifactPreferenceEntity preference, ArtifactEntity artifact) {
        return new VersionPreferenceVO(preference.getFamily(), artifact.getId(), artifact.getVersionNo());
    }

    static String familyOfType(String artifactType) {
        if (artifactType == null) {
            return "";
        }
        if (artifactType.startsWith("COURSEWARE_") || "PPTX".equals(artifactType)) {
            return COURSEWARE;
        }
        return "";
    }
}
