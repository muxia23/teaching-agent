package com.teachingagent.generation.repository;

import com.teachingagent.generation.entity.GenerationJobEntity;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface GenerationJobMapper {

    @Insert("""
            INSERT INTO generation_jobs (
              id, project_id, job_type, title, output_type, status, progress, artifact_count,
              request_payload, result_summary, content_profile, source_selection, render_options, created_by, error_message,
              created_at, updated_at, started_at, finished_at
            ) VALUES (
              #{id}, #{projectId}, #{jobType}, #{title}, #{outputType}, #{status}, #{progress}, #{artifactCount},
              #{requestPayload}, #{resultSummary}, #{contentProfile}, #{sourceSelection}, #{renderOptions}, #{createdBy}, #{errorMessage},
              #{createdAt}, #{updatedAt}, #{startedAt}, #{finishedAt}
            )
            """)
    int insert(GenerationJobEntity entity);

    @Select("""
            <script>
            SELECT * FROM generation_jobs
            WHERE project_id = #{projectId}
            <if test='status != null and status != ""'>
              AND status = #{status}
            </if>
            <if test='jobType != null and jobType != ""'>
              AND job_type = #{jobType}
            </if>
            <if test='outputType != null and outputType != ""'>
              AND output_type = #{outputType}
            </if>
            ORDER BY created_at ${sortDirection}, id ${sortDirection}
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<GenerationJobEntity> list(@Param("projectId") String projectId,
                                   @Param("status") String status,
                                   @Param("jobType") String jobType,
                                   @Param("outputType") String outputType,
                                   @Param("sortDirection") String sortDirection,
                                   @Param("limit") int limit,
                                   @Param("offset") int offset);

    @Select("""
            <script>
            SELECT count(*) FROM generation_jobs
            WHERE project_id = #{projectId}
            <if test='status != null and status != ""'>
              AND status = #{status}
            </if>
            <if test='jobType != null and jobType != ""'>
              AND job_type = #{jobType}
            </if>
            <if test='outputType != null and outputType != ""'>
              AND output_type = #{outputType}
            </if>
            </script>
            """)
    long count(@Param("projectId") String projectId,
               @Param("status") String status,
               @Param("jobType") String jobType,
               @Param("outputType") String outputType);

    @Select("SELECT * FROM generation_jobs WHERE id = #{id}")
    GenerationJobEntity findById(@Param("id") String id);

    @Update("""
            UPDATE generation_jobs
            SET status = #{status}, progress = #{progress}, artifact_count = #{artifactCount},
                request_payload = #{requestPayload}, result_summary = #{resultSummary}, error_message = #{errorMessage},
                started_at = #{startedAt}, finished_at = #{finishedAt}, updated_at = #{updatedAt}
            WHERE id = #{id}
            """)
    int updateStatus(GenerationJobEntity entity);

    @Select("""
            SELECT count(*) FROM generation_jobs
            WHERE project_id = #{projectId} AND status IN ('PENDING','RUNNING')
            """)
    long countActiveJobs(@Param("projectId") String projectId);
}
