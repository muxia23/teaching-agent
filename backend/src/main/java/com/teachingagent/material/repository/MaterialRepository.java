package com.teachingagent.material.repository;

import com.teachingagent.material.entity.MaterialEntity;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public class MaterialRepository {

    private final MaterialMapper materialMapper;

    public MaterialRepository(MaterialMapper materialMapper) {
        this.materialMapper = materialMapper;
    }

    public List<MaterialEntity> listByProject(String projectId, String keyword, String fileType, String parseStatus,
                                              String sortDirection, int page, int pageSize) {
        int offset = (page - 1) * pageSize;
        return materialMapper.listByProject(projectId, keyword, fileType, parseStatus, sortDirection, pageSize, offset);
    }

    public long countByProject(String projectId, String keyword, String fileType, String parseStatus) {
        return materialMapper.countByProject(projectId, keyword, fileType, parseStatus);
    }

    public Optional<MaterialEntity> findById(String id) {
        return Optional.ofNullable(materialMapper.findById(id));
    }

    public List<MaterialEntity> findByIds(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return materialMapper.findByIds(ids);
    }

    public void save(MaterialEntity entity) {
        materialMapper.insert(entity);
    }

    public boolean update(MaterialEntity entity) {
        return materialMapper.update(entity) > 0;
    }

    public boolean delete(String id, OffsetDateTime updatedAt) {
        return materialMapper.delete(id, updatedAt) > 0;
    }
}
