package com.teachingagent.moodle.repository;

import com.teachingagent.moodle.entity.MoodlePublicationEntity;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public class MoodlePublicationRepository {

    private final MoodlePublicationMapper mapper;

    public MoodlePublicationRepository(MoodlePublicationMapper mapper) {
        this.mapper = mapper;
    }

    public void save(MoodlePublicationEntity entity) {
        mapper.insert(entity);
    }

    public Optional<MoodlePublicationEntity> findLatest(String projectId) {
        return Optional.ofNullable(mapper.findLatest(projectId));
    }
}
