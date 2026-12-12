package com.teachingagent.material.repository;

import com.teachingagent.material.entity.MaterialUploadRecordEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface MaterialUploadRecordMapper {

    @Insert("""
            INSERT INTO material_upload_records (
              id, material_id, project_id, original_file_name, mime_type, file_size, upload_status, error_message, created_at, updated_at
            ) VALUES (
              #{id}, #{materialId}, #{projectId}, #{originalFileName}, #{mimeType}, #{fileSize}, #{uploadStatus}, #{errorMessage}, #{createdAt}, #{updatedAt}
            )
            """)
    int insert(MaterialUploadRecordEntity entity);

    @Select("SELECT count(*) FROM material_upload_records WHERE material_id = #{materialId}")
    long countByMaterialId(@Param("materialId") String materialId);
}
