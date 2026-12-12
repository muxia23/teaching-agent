package com.teachingagent.generation.repository;

import com.teachingagent.generation.entity.GenerationSourceEntity;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class GenerationSourceRepository {

    private final GenerationSourceMapper mapper;

    public GenerationSourceRepository(GenerationSourceMapper mapper) {
        this.mapper = mapper;
    }

    public void save(GenerationSourceEntity entity) {
        mapper.insert(entity);
    }

    public Optional<GenerationSourceEntity> findById(String id) {
        return Optional.ofNullable(mapper.findById(id));
    }

    public List<GenerationSourceEntity> listByGenerationJob(String generationJobId, int page, int pageSize) {
        int offset = (page - 1) * pageSize;
        return mapper.listByGenerationJob(generationJobId, pageSize, offset);
    }

    public long countByGenerationJob(String generationJobId) {
        return mapper.countByGenerationJob(generationJobId);
    }

    public void updateStatus(GenerationSourceEntity entity) {
        mapper.updateStatus(entity);
    }

    public long countByJobAndVersion(String generationJobId, int versionNo) {
        return mapper.countByJobAndVersion(generationJobId, versionNo);
    }
}
