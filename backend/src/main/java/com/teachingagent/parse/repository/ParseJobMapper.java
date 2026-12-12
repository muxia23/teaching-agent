package com.teachingagent.parse.repository;

import com.teachingagent.parse.entity.ParseJobEntity;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface ParseJobMapper {

    @Select("""
            <script>
            SELECT * FROM parse_jobs
            WHERE project_id = #{projectId}
            <if test='status != null and status != ""'>
              AND status = #{status}
            </if>
            <if test='materialId != null and materialId != ""'>
              AND (material_id = #{materialId} OR material_ids LIKE CONCAT('%', #{materialId}, '%'))
            </if>
            ORDER BY created_at ${sortDirection}
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<ParseJobEntity> list(@Param("projectId") String projectId,
                              @Param("status") String status,
                              @Param("materialId") String materialId,
                              @Param("sortDirection") String sortDirection,
                              @Param("limit") int limit,
                              @Param("offset") int offset);

    @Select("""
            <script>
            SELECT count(*) FROM parse_jobs
            WHERE project_id = #{projectId}
            <if test='status != null and status != ""'>
              AND status = #{status}
            </if>
            <if test='materialId != null and materialId != ""'>
              AND (material_id = #{materialId} OR material_ids LIKE CONCAT('%', #{materialId}, '%'))
            </if>
            </script>
            """)
    long count(@Param("projectId") String projectId,
               @Param("status") String status,
               @Param("materialId") String materialId);

    @Select("SELECT * FROM parse_jobs WHERE id = #{id}")
    ParseJobEntity findById(@Param("id") String id);

    @Insert("""
            INSERT INTO parse_jobs (
              id, project_id, material_id, material_ids, job_type, parse_mode, status, progress, stage, created_by, created_at, updated_at, started_at, finished_at,
              error_message, result_summary, total_materials, succeeded_materials, failed_materials, total_fragments, total_characters
            ) VALUES (
              #{id}, #{projectId}, #{materialId}, #{materialIds}, #{jobType}, #{parseMode}, #{status}, #{progress}, #{stage}, #{createdBy}, #{createdAt}, #{updatedAt}, #{startedAt}, #{finishedAt},
              #{errorMessage}, #{resultSummary}, #{totalMaterials}, #{succeededMaterials}, #{failedMaterials}, #{totalFragments}, #{totalCharacters}
            )
            """)
    int insert(ParseJobEntity entity);

    @Update("""
            UPDATE parse_jobs
            SET status = #{status}, progress = #{progress}, stage = #{stage}, started_at = #{startedAt},
                finished_at = #{finishedAt}, error_message = #{errorMessage}, result_summary = #{resultSummary},
                succeeded_materials = #{succeededMaterials}, failed_materials = #{failedMaterials},
                total_fragments = #{totalFragments}, total_characters = #{totalCharacters}, updated_at = #{updatedAt}
            WHERE id = #{id}
            """)
    int update(ParseJobEntity entity);
}
