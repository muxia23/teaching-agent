package com.teachingagent.generation.repository;

import com.teachingagent.generation.entity.GenerationSourceEntity;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface GenerationSourceMapper {

    @Insert("""
            INSERT INTO generation_sources (
              id, project_id, generation_job_id, source_type, file_name, mime_type, file_size, version_no,
              checksum, storage_provider, storage_key, storage_path, status, note, created_by, created_at, updated_at
            ) VALUES (
              #{id}, #{projectId}, #{generationJobId}, #{sourceType}, #{fileName}, #{mimeType}, #{fileSize}, #{versionNo},
              #{checksum}, #{storageProvider}, #{storageKey}, #{storagePath}, #{status}, #{note}, #{createdBy}, #{createdAt}, #{updatedAt}
            )
            """)
    int insert(GenerationSourceEntity entity);

    @Select("SELECT * FROM generation_sources WHERE id = #{id}")
    GenerationSourceEntity findById(@Param("id") String id);

    @Select("""
            SELECT * FROM generation_sources
            WHERE generation_job_id = #{generationJobId}
            ORDER BY version_no DESC, created_at DESC, id DESC
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<GenerationSourceEntity> listByGenerationJob(@Param("generationJobId") String generationJobId,
                                                     @Param("limit") int limit,
                                                     @Param("offset") int offset);

    @Select("SELECT count(*) FROM generation_sources WHERE generation_job_id = #{generationJobId}")
    long countByGenerationJob(@Param("generationJobId") String generationJobId);

    @Update("""
            UPDATE generation_sources
            SET status = #{status}, checksum = #{checksum}, note = #{note}, updated_at = #{updatedAt}
            WHERE id = #{id}
            """)
    int updateStatus(GenerationSourceEntity entity);

    @Select("SELECT count(*) FROM generation_sources WHERE generation_job_id = #{generationJobId} AND version_no = #{versionNo}")
    long countByJobAndVersion(@Param("generationJobId") String generationJobId, @Param("versionNo") int versionNo);
}
