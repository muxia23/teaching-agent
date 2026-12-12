package com.teachingagent.artifact.repository;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.OffsetDateTime;

@Mapper
public interface DeckSettingsMapper {

    @Select("SELECT auto_save FROM deck_settings WHERE project_id = #{projectId} AND user_id = #{userId}")
    Boolean findAutoSave(@Param("projectId") String projectId, @Param("userId") String userId);

    @Insert("""
            INSERT INTO deck_settings (project_id, user_id, auto_save, updated_at)
            VALUES (#{projectId}, #{userId}, #{autoSave}, #{updatedAt})
            """)
    int insert(@Param("projectId") String projectId, @Param("userId") String userId,
               @Param("autoSave") boolean autoSave, @Param("updatedAt") OffsetDateTime updatedAt);

    @Update("""
            UPDATE deck_settings SET auto_save = #{autoSave}, updated_at = #{updatedAt}
            WHERE project_id = #{projectId} AND user_id = #{userId}
            """)
    int update(@Param("projectId") String projectId, @Param("userId") String userId,
               @Param("autoSave") boolean autoSave, @Param("updatedAt") OffsetDateTime updatedAt);
}
