package com.teachingagent.artifact.repository;

import com.teachingagent.artifact.entity.DeckDraftEntity;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public class DeckDraftRepository {

    private final DeckDraftMapper mapper;

    public DeckDraftRepository(DeckDraftMapper mapper) {
        this.mapper = mapper;
    }

    public Optional<DeckDraftEntity> find(String projectId) {
        return Optional.ofNullable(mapper.find(projectId));
    }

    public void save(DeckDraftEntity entity) {
        if (mapper.find(entity.getProjectId()) == null) {
            mapper.insert(entity);
        } else {
            mapper.update(entity);
        }
    }

    public void delete(String projectId) {
        mapper.delete(projectId);
    }
}
