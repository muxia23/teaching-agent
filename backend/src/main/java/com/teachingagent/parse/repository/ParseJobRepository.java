package com.teachingagent.parse.repository;

import com.teachingagent.parse.entity.ParseJobEntity;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class ParseJobRepository {

    private final ParseJobMapper parseJobMapper;

    public ParseJobRepository(ParseJobMapper parseJobMapper) {
        this.parseJobMapper = parseJobMapper;
    }

    public List<ParseJobEntity> list(String projectId, String status, String materialId, String sortDirection, int page, int pageSize) {
        int offset = (page - 1) * pageSize;
        return parseJobMapper.list(projectId, status, materialId, sortDirection, pageSize, offset);
    }

    public long count(String projectId, String status, String materialId) {
        return parseJobMapper.count(projectId, status, materialId);
    }

    public Optional<ParseJobEntity> findById(String id) {
        return Optional.ofNullable(parseJobMapper.findById(id));
    }

    public void save(ParseJobEntity entity) {
        parseJobMapper.insert(entity);
    }

    public boolean update(ParseJobEntity entity) {
        return parseJobMapper.update(entity) > 0;
    }
}
