package com.teachingagent.moodle.repository;

import com.teachingagent.moodle.entity.MoodlePublicationEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface MoodlePublicationMapper {

    @Insert("""
            INSERT INTO moodle_publications (
              id, project_id, moodle_course_id, course_url, status, file_names, error_message, created_at
            ) VALUES (
              #{id}, #{projectId}, #{moodleCourseId}, #{courseUrl}, #{status}, #{fileNames}, #{errorMessage}, #{createdAt}
            )
            """)
    int insert(MoodlePublicationEntity entity);

    @Select("""
            SELECT * FROM moodle_publications
            WHERE project_id = #{projectId}
            ORDER BY created_at DESC, id DESC
            LIMIT 1
            """)
    MoodlePublicationEntity findLatest(@Param("projectId") String projectId);
}
