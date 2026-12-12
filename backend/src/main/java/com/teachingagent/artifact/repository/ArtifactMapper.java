package com.teachingagent.artifact.repository;

import com.teachingagent.artifact.entity.ArtifactEntity;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface ArtifactMapper {

    @Insert("""
            INSERT INTO artifacts (
              id, project_id, generation_job_id, artifact_type, file_name, mime_type, file_size,
              version_no, checksum, preview_supported, storage_provider, storage_key, storage_path, status, created_at, updated_at
            ) VALUES (
              #{id}, #{projectId}, #{generationJobId}, #{artifactType}, #{fileName}, #{mimeType}, #{fileSize},
              #{versionNo}, #{checksum}, #{previewSupported}, #{storageProvider}, #{storageKey}, #{storagePath}, #{status}, #{createdAt}, #{updatedAt}
            )
            """)
    int insert(ArtifactEntity entity);

    @Select("""
            <script>
            SELECT * FROM artifacts
            WHERE project_id = #{projectId}
            <if test='artifactType != null and artifactType != ""'>
              AND artifact_type = #{artifactType}
            </if>
            <if test='generationJobId != null and generationJobId != ""'>
              AND generation_job_id = #{generationJobId}
            </if>
            ORDER BY created_at ${sortDirection}, id ${sortDirection}
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<ArtifactEntity> listByProject(@Param("projectId") String projectId,
                                       @Param("artifactType") String artifactType,
                                       @Param("generationJobId") String generationJobId,
                                       @Param("sortDirection") String sortDirection,
                                       @Param("limit") int limit,
                                       @Param("offset") int offset);

    @Select("""
            <script>
            SELECT count(*) FROM artifacts
            WHERE project_id = #{projectId}
            <if test='artifactType != null and artifactType != ""'>
              AND artifact_type = #{artifactType}
            </if>
            <if test='generationJobId != null and generationJobId != ""'>
              AND generation_job_id = #{generationJobId}
            </if>
            </script>
            """)
    long countByProject(@Param("projectId") String projectId,
                        @Param("artifactType") String artifactType,
                        @Param("generationJobId") String generationJobId);

    @Select("SELECT * FROM artifacts WHERE id = #{id}")
    ArtifactEntity findById(@Param("id") String id);

    @Select("SELECT * FROM artifacts WHERE generation_job_id = #{generationJobId} ORDER BY created_at DESC, id DESC LIMIT #{limit} OFFSET #{offset}")
    List<ArtifactEntity> listByGenerationJob(@Param("generationJobId") String generationJobId,
                                             @Param("limit") int limit,
                                             @Param("offset") int offset);

    @Select("SELECT count(*) FROM artifacts WHERE generation_job_id = #{generationJobId}")
    long countByGenerationJob(@Param("generationJobId") String generationJobId);

    @Select("""
            <script>
            SELECT MAX(version_no) FROM artifacts
            WHERE project_id = #{projectId}
              AND artifact_type IN
              <foreach collection='artifactTypes' item='artifactType' open='(' separator=',' close=')'>
                #{artifactType}
              </foreach>
            </script>
            """)
    Integer findMaxVersionNoByProjectAndArtifactTypes(@Param("projectId") String projectId,
                                                      @Param("artifactTypes") List<String> artifactTypes);

    @Delete("DELETE FROM artifacts WHERE generation_job_id = #{generationJobId}")
    int deleteByGenerationJobId(@Param("generationJobId") String generationJobId);

    @Select("""
            SELECT * FROM artifacts
            WHERE project_id = #{projectId}
              AND status = 'READY'
              AND artifact_type IN (
                'COURSEWARE_PPTX', 'PPTX', 'COURSEWARE_HTML'
              )
            ORDER BY created_at DESC, version_no DESC, id DESC
            LIMIT 100
            """)
    List<ArtifactEntity> listPublishable(@Param("projectId") String projectId);
}
