package com.teachingagent.artifact.repository;

import com.teachingagent.artifact.entity.ArtifactPreferenceEntity;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class ArtifactPreferenceRepository {

    private final ArtifactPreferenceMapper mapper;

    public ArtifactPreferenceRepository(ArtifactPreferenceMapper mapper) {
        this.mapper = mapper;
    }

    public void save(ArtifactPreferenceEntity entity) {
        if (mapper.find(entity.getProjectId(), entity.getFamily()) == null) {
            mapper.insert(entity);
        } else {
            mapper.update(entity);
        }
    }

    public List<ArtifactPreferenceEntity> listByProject(String projectId) {
        return mapper.listByProject(projectId);
    }
}
