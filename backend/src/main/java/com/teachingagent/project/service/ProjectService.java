package com.teachingagent.project.service;

import com.teachingagent.auth.dto.UserSummaryVO;
import com.teachingagent.auth.security.CurrentUser;
import com.teachingagent.auth.security.CurrentUserContext;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.common.pagination.PageInfo;
import com.teachingagent.common.pagination.PageResult;
import com.teachingagent.common.util.TagCodec;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.project.dto.ProjectCreateRequest;
import com.teachingagent.project.dto.ProjectMetricsVO;
import com.teachingagent.project.dto.ProjectUpdateRequest;
import com.teachingagent.project.dto.ProjectVO;
import com.teachingagent.project.entity.ProjectEntity;
import com.teachingagent.project.enums.ProjectAccessLevel;
import com.teachingagent.project.enums.ProjectQueryScope;
import com.teachingagent.project.enums.ProjectStatus;
import com.teachingagent.project.enums.ProjectVisibility;
import com.teachingagent.project.repository.ProjectRepository;
import com.teachingagent.user.entity.UserEntity;
import com.teachingagent.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final TimeProvider timeProvider;

    public ProjectService(ProjectRepository projectRepository,
                          UserRepository userRepository,
                          TimeProvider timeProvider) {
        this.projectRepository = projectRepository;
        this.userRepository = userRepository;
        this.timeProvider = timeProvider;
    }

    public PageResult<ProjectVO> list(int page, int pageSize, String sortDirection, String keyword,
                                      String status, String subject, String gradeLevel, String organizationId, String scope) {
        CurrentUser currentUser = requireCurrentUser();
        validateProjectStatus(status, "status");
        String sort = normalizeSortDirection(sortDirection);
        normalizeScope(scope);
        // Lessons are owner-only; organization membership and shared scope are ignored.
        String ownerScope = ProjectQueryScope.MINE.name();
        List<ProjectEntity> items = projectRepository.list(
                keyword, status, subject, gradeLevel, null, currentUser.id(), ownerScope, sort, page, pageSize
        );
        long total = projectRepository.count(keyword, status, subject, gradeLevel, null, currentUser.id(), ownerScope);
        return new PageResult<>(items.stream().map(this::toVO).toList(), PageInfo.of(page, pageSize, total));
    }

    @Transactional
    public ProjectVO create(ProjectCreateRequest request) {
        CurrentUser currentUser = requireCurrentUser();
        if (projectRepository.countByOwnerAndName(currentUser.id(), request.name()) > 0) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "A lesson with this name already exists.");
        }
        OffsetDateTime now = timeProvider.now();
        ProjectEntity entity = new ProjectEntity();
        entity.setId("proj_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        entity.setName(request.name());
        entity.setSubject(request.subject());
        entity.setGradeLevel(request.gradeLevel());
        entity.setSemester(request.semester());
        entity.setChapterTitle(request.chapterTitle());
        entity.setDescription(request.description());
        entity.setStatus(ProjectStatus.DRAFT.name());
        entity.setTags(TagCodec.encode(request.tags()));
        entity.setOwnerId(currentUser.id());
        String organizationId = normalizeOrganizationId(request.organizationId());
        String visibility = normalizeVisibilityOrDefault(request.visibility());
        rejectSharedVisibility(visibility);
        entity.setOrganizationId(organizationId);
        entity.setVisibility(visibility);
        entity.setMaterialCount(0);
        entity.setParsedMaterialCount(0);
        entity.setFragmentCount(0);
        entity.setParseJobCount(0);
        entity.setGenerationJobCount(0);
        entity.setArtifactCount(0);
        entity.setInteractiveResourceCount(0);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        entity.setDeleted(false);
        projectRepository.save(entity);
        return toVO(entity);
    }

    public ProjectVO get(String projectId) {
        return toVO(requireReadableProject(projectId));
    }

    @Transactional
    public ProjectVO update(String projectId, ProjectUpdateRequest request) {
        ProjectEntity existing = requireWritableProject(projectId);
        if (request.isEmptyPatch()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Provide at least one field to update.");
        }
        validateProjectStatus(request.status(), "status");
        if (ProjectStatus.ARCHIVED.name().equals(existing.getStatus())
                && request.status() == null
                && (request.name() != null || request.subject() != null || request.description() != null)) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "This lesson is archived. Core details cannot be changed.");
        }
        ProjectEntity patch = new ProjectEntity();
        patch.setId(existing.getId());
        patch.setName(request.name());
        patch.setSubject(request.subject());
        patch.setGradeLevel(request.gradeLevel());
        patch.setSemester(request.semester());
        patch.setChapterTitle(request.chapterTitle());
        patch.setDescription(request.description());
        patch.setStatus(request.status());
        patch.setTags(request.tags() == null ? null : TagCodec.encode(request.tags()));
        String nextOrganizationId = request.organizationId() == null
                ? existing.getOrganizationId()
                : normalizeOrganizationId(request.organizationId());
        String nextVisibility = request.visibility() == null
                ? normalizePersistedVisibility(existing.getVisibility())
                : normalizeVisibility(request.visibility());
        rejectSharedVisibility(nextVisibility);
        patch.setOrganizationId(request.organizationId() == null ? null : nextOrganizationId);
        patch.setVisibility(request.visibility() == null ? null : nextVisibility);
        patch.setUpdatedAt(timeProvider.now());
        projectRepository.update(patch);
        return get(projectId);
    }

    @Transactional
    public void delete(String projectId) {
        requireWritableProject(projectId);
        if (projectRepository.countRunningParseJobs(projectId) > 0) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "This lesson still has a running task and cannot be deleted.");
        }
        projectRepository.delete(projectId, timeProvider.now());
    }

    public ProjectEntity getEntity(String projectId) {
        return projectRepository.findById(projectId).orElseThrow(() -> new AppException(ErrorCode.PROJECT_NOT_FOUND));
    }

    public ProjectEntity requireReadableProject(String projectId) {
        ProjectEntity project = getEntity(projectId);
        CurrentUser currentUser = requireCurrentUser();
        if (!canRead(project, currentUser)) {
            throw new AppException(ErrorCode.FORBIDDEN, "You do not have access to this lesson.");
        }
        return project;
    }

    public ProjectEntity requireWritableProject(String projectId) {
        ProjectEntity project = getEntity(projectId);
        CurrentUser currentUser = requireCurrentUser();
        if (!canWrite(project, currentUser)) {
            throw new AppException(ErrorCode.FORBIDDEN, "You cannot edit this lesson.");
        }
        return project;
    }

    @Transactional
    public void adjustInteractiveResourceCount(String projectId, int delta) {
        getEntity(projectId);
        projectRepository.adjustInteractiveResourceCount(projectId, delta, timeProvider.now());
    }

    @Transactional
    public void updateContentMetrics(String projectId, int materialCount, int parsedMaterialCount,
                                     int fragmentCount, int parseJobCount, OffsetDateTime updatedAt) {
        getEntity(projectId);
        projectRepository.updateContentMetrics(
                projectId,
                materialCount,
                parsedMaterialCount,
                fragmentCount,
                parseJobCount,
                updatedAt
        );
    }

    private ProjectVO toVO(ProjectEntity entity) {
        UserEntity owner = userRepository.findById(entity.getOwnerId()).orElse(null);
        UserSummaryVO ownerSummary = owner == null ? new UserSummaryVO(entity.getOwnerId(), "unknown") : new UserSummaryVO(owner.getId(), owner.getName());
        return new ProjectVO(
                entity.getId(),
                entity.getName(),
                entity.getName(),
                entity.getSubject(),
                entity.getGradeLevel(),
                entity.getGradeLevel(),
                entity.getSemester(),
                entity.getChapterTitle(),
                entity.getDescription(),
                entity.getStatus(),
                TagCodec.decode(entity.getTags()),
                entity.getOwnerId(),
                ownerSummary,
                entity.getOrganizationId(),
                null,
                normalizePersistedVisibility(entity.getVisibility()),
                resolveAccessLevel(entity),
                new ProjectMetricsVO(
                        entity.getMaterialCount(),
                        entity.getParsedMaterialCount(),
                        entity.getFragmentCount(),
                        entity.getParseJobCount(),
                        entity.getGenerationJobCount(),
                        entity.getArtifactCount(),
                        entity.getInteractiveResourceCount()
                ),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    private String normalizeSortDirection(String sortDirection) {
        if ("ASC".equalsIgnoreCase(sortDirection)) {
            return "ASC";
        }
        if ("DESC".equalsIgnoreCase(sortDirection) || sortDirection == null || sortDirection.isBlank()) {
            return "DESC";
        }
        throw new AppException(ErrorCode.VALIDATION_ERROR, "sortDirection must be ASC or DESC.");
    }

    private void validateProjectStatus(String status, String fieldName) {
        if (status == null || status.isBlank()) {
            return;
        }
        try {
            ProjectStatus.valueOf(status);
        } catch (IllegalArgumentException ex) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, fieldName + " is not a valid status: " + status);
        }
    }

    private String normalizeScope(String scope) {
        if (scope == null || scope.isBlank()) {
            return ProjectQueryScope.ALL.name();
        }
        try {
            return ProjectQueryScope.valueOf(scope.trim().toUpperCase()).name();
        } catch (IllegalArgumentException ex) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "scope must be ALL, MINE, or SHARED.");
        }
    }

    private String normalizeVisibilityOrDefault(String visibility) {
        if (visibility == null || visibility.isBlank()) {
            return ProjectVisibility.PRIVATE.name();
        }
        return normalizeVisibility(visibility);
    }

    private String normalizeVisibility(String visibility) {
        try {
            return ProjectVisibility.valueOf(visibility.trim().toUpperCase()).name();
        } catch (IllegalArgumentException ex) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "visibility must be PRIVATE or SHARED.");
        }
    }

    private String normalizePersistedVisibility(String visibility) {
        return visibility == null || visibility.isBlank() ? ProjectVisibility.PRIVATE.name() : visibility;
    }

    private String resolveAccessLevel(ProjectEntity entity) {
        CurrentUser currentUser = CurrentUserContext.get();
        if (isOwner(entity, currentUser)) {
            return ProjectAccessLevel.OWNER.name();
        }
        return ProjectAccessLevel.VIEWER.name();
    }

    private boolean canRead(ProjectEntity project, CurrentUser currentUser) {
        return isOwner(project, currentUser);
    }

    private boolean canWrite(ProjectEntity project, CurrentUser currentUser) {
        return isOwner(project, currentUser);
    }

    private boolean isOwner(ProjectEntity project, CurrentUser currentUser) {
        return project != null
                && currentUser != null
                && project.getOwnerId() != null
                && project.getOwnerId().equals(currentUser.id());
    }

    private void rejectSharedVisibility(String visibility) {
        if (ProjectVisibility.SHARED.name().equals(visibility)) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Shared lessons are not supported.");
        }
    }

    private String normalizeOrganizationId(String organizationId) {
        if (organizationId == null) {
            return null;
        }
        String normalized = organizationId.trim();
        return normalized.isBlank() ? null : normalized;
    }

    private CurrentUser requireCurrentUser() {
        CurrentUser currentUser = CurrentUserContext.get();
        if (currentUser == null) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        return currentUser;
    }
}
