package com.teachingagent.generation.repository;

import com.teachingagent.generation.entity.GenerationJobEntity;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class GenerationJobRepository {

    private final GenerationJobMapper mapper;

    public GenerationJobRepository(GenerationJobMapper mapper) {
        this.mapper = mapper;
    }

    public void save(GenerationJobEntity entity) {
        mapper.insert(entity);
    }

    public List<GenerationJobEntity> list(String projectId, String status, String jobType, String outputType, String sortDirection, int page, int pageSize) {
        int offset = (page - 1) * pageSize;
        return mapper.list(projectId, status, jobType, outputType, sortDirection, pageSize, offset);
    }

    public long count(String projectId, String status, String jobType, String outputType) {
        return mapper.count(projectId, status, jobType, outputType);
    }

    public Optional<GenerationJobEntity> findById(String id) {
        return Optional.ofNullable(mapper.findById(id));
    }

    public void updateStatus(GenerationJobEntity entity) {
        mapper.updateStatus(entity);
    }

    public long countActiveJobs(String projectId) {
        return mapper.countActiveJobs(projectId);
    }
}
