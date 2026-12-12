package com.teachingagent.generation.repository;

import com.teachingagent.generation.entity.GenerationJobFragmentEntity;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class GenerationJobFragmentRepository {

    private final GenerationJobFragmentMapper mapper;

    public GenerationJobFragmentRepository(GenerationJobFragmentMapper mapper) {
        this.mapper = mapper;
    }

    public void save(GenerationJobFragmentEntity entity) {
        mapper.insert(entity);
    }

    public void deleteByGenerationJobId(String generationJobId) {
        mapper.deleteByGenerationJobId(generationJobId);
    }

    public List<String> listFragmentIdsByGenerationJobId(String generationJobId) {
        return mapper.listFragmentIdsByGenerationJobId(generationJobId);
    }
}
