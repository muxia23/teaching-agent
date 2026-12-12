package com.teachingagent.material.repository;

import com.teachingagent.material.entity.MaterialUploadRecordEntity;
import org.springframework.stereotype.Repository;

@Repository
public class MaterialUploadRecordRepository {

    private final MaterialUploadRecordMapper mapper;

    public MaterialUploadRecordRepository(MaterialUploadRecordMapper mapper) {
        this.mapper = mapper;
    }

    public void save(MaterialUploadRecordEntity entity) {
        mapper.insert(entity);
    }

    public long countByMaterialId(String materialId) {
        return mapper.countByMaterialId(materialId);
    }
}
