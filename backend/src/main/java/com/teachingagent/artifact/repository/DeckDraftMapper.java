package com.teachingagent.artifact.repository;

import com.teachingagent.artifact.entity.DeckDraftEntity;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface DeckDraftMapper {

    @Insert("""
            INSERT INTO deck_drafts (project_id, base_artifact_id, change_count, undone_count, steps, created_at, updated_at)
            VALUES (#{projectId}, #{baseArtifactId}, #{changeCount}, #{undoneCount}, #{steps}, #{createdAt}, #{updatedAt})
            """)
    int insert(DeckDraftEntity entity);

    @Update("""
            UPDATE deck_drafts
            SET base_artifact_id = #{baseArtifactId}, change_count = #{changeCount}, undone_count = #{undoneCount},
                steps = #{steps}, updated_at = #{updatedAt}
            WHERE project_id = #{projectId}
            """)
    int update(DeckDraftEntity entity);

    @Select("SELECT * FROM deck_drafts WHERE project_id = #{projectId}")
    DeckDraftEntity find(@Param("projectId") String projectId);

    @Delete("DELETE FROM deck_drafts WHERE project_id = #{projectId}")
    int delete(@Param("projectId") String projectId);
}
