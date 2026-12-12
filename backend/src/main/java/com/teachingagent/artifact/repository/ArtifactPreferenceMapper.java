package com.teachingagent.artifact.repository;

import com.teachingagent.artifact.entity.ArtifactPreferenceEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface ArtifactPreferenceMapper {

    @Insert("""
            INSERT INTO artifact_preferences (project_id, family, artifact_id, updated_at)
            VALUES (#{projectId}, #{family}, #{artifactId}, #{updatedAt})
            """)
    int insert(ArtifactPreferenceEntity entity);

    @Update("""
            UPDATE artifact_preferences
            SET artifact_id = #{artifactId}, updated_at = #{updatedAt}
            WHERE project_id = #{projectId} AND family = #{family}
            """)
    int update(ArtifactPreferenceEntity entity);

    @Select("""
            SELECT * FROM artifact_preferences
            WHERE project_id = #{projectId} AND family = #{family}
            """)
    ArtifactPreferenceEntity find(@Param("projectId") String projectId, @Param("family") String family);

    @Select("""
            SELECT * FROM artifact_preferences
            WHERE project_id = #{projectId}
            ORDER BY family ASC
            """)
    List<ArtifactPreferenceEntity> listByProject(@Param("projectId") String projectId);
}
