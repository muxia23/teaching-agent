package com.teachingagent.project.repository;

import com.teachingagent.project.entity.ProjectEntity;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public class ProjectRepository {

    private final ProjectMapper projectMapper;

    public ProjectRepository(ProjectMapper projectMapper) {
        this.projectMapper = projectMapper;
    }

    public List<ProjectEntity> list(String keyword, String status, String subject, String gradeLevel,
                                    String organizationId, String currentUserId, String scope, String sortDirection, int page, int pageSize) {
        int offset = (page - 1) * pageSize;
        return projectMapper.list(keyword, status, subject, gradeLevel, organizationId, currentUserId, scope, sortDirection, pageSize, offset);
    }

    public long count(String keyword, String status, String subject, String gradeLevel,
                      String organizationId, String currentUserId, String scope) {
        return projectMapper.count(keyword, status, subject, gradeLevel, organizationId, currentUserId, scope);
    }

    public Optional<ProjectEntity> findById(String id) {
        return Optional.ofNullable(projectMapper.findById(id));
    }

    public long countByOwnerAndName(String ownerId, String name) {
        return projectMapper.countByOwnerAndName(ownerId, name);
    }

    public long countByOrganizationIdAndOwnerId(String organizationId, String ownerId) {
        return projectMapper.countByOrganizationIdAndOwnerId(organizationId, ownerId);
    }

    public long countRunningParseJobs(String projectId) {
        return projectMapper.countRunningParseJobs(projectId);
    }

    public void save(ProjectEntity entity) {
        projectMapper.insert(entity);
    }

    public boolean update(ProjectEntity entity) {
        return projectMapper.update(entity) > 0;
    }

    public boolean delete(String id, OffsetDateTime updatedAt) {
        return projectMapper.delete(id, updatedAt) > 0;
    }

    public boolean adjustInteractiveResourceCount(String id, int delta, OffsetDateTime updatedAt) {
        return projectMapper.adjustInteractiveResourceCount(id, delta, updatedAt) > 0;
    }

    public boolean updateContentMetrics(String id, int materialCount, int parsedMaterialCount,
                                        int fragmentCount, int parseJobCount, OffsetDateTime updatedAt) {
        return projectMapper.updateContentMetrics(
                id,
                materialCount,
                parsedMaterialCount,
                fragmentCount,
                parseJobCount,
                updatedAt
        ) > 0;
    }
}
