package com.teachingagent.course;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.OffsetDateTime;
import java.util.List;

@Mapper
public interface SemesterCourseMapper {

    record Summary(String id, String name, String semester, String status) {}

    record Course(String id, String ownerId, String name, String semester, String sourceName,
                  String sourceText, String goalsJson, String status, String taskId, String errorMessage,
                  OffsetDateTime updatedAt, String libraryProjectId) {}

    /** The course library a lesson searches, with the lesson's week topic and outline. */
    record LessonLibrary(String libraryProjectId, String topic, String outlineJson) {}

    record Week(String courseId, int weekNo, String topic, String outlineJson, int outlineRevision,
                String projectId) {}

    @Select("""
            SELECT id, name, semester, status FROM semester_courses
            WHERE owner_id = #{ownerId} ORDER BY updated_at DESC, id DESC
            """)
    List<Summary> list(String ownerId);

    @Select("SELECT * FROM semester_courses WHERE id = #{id}")
    Course find(String id);

    @Select("SELECT * FROM semester_courses WHERE id = #{id} AND owner_id = #{ownerId} FOR UPDATE")
    Course lockOwned(@Param("id") String id, @Param("ownerId") String ownerId);

    @Insert("""
            INSERT INTO semester_courses (id, owner_id, name, semester, source_name, source_text,
                status, task_id, updated_at)
            VALUES (#{id}, #{ownerId}, #{name}, #{semester}, #{sourceName}, #{sourceText},
                #{status}, #{taskId}, #{updatedAt})
            """)
    void insert(Course course);

    @Update("""
            UPDATE semester_courses
            SET status = #{status}, task_id = #{taskId}, error_message = NULL, updated_at = #{now}
            WHERE id = #{id}
            """)
    void begin(@Param("id") String id, @Param("status") String status, @Param("taskId") String taskId,
               @Param("now") OffsetDateTime now);

    @Update("""
            UPDATE semester_courses
            SET status = #{status}, goals_json = COALESCE(#{goalsJson}, goals_json),
                error_message = #{errorMessage}, updated_at = #{now}
            WHERE id = #{id} AND task_id = #{taskId} AND status IN ('PARSING', 'DRAFTING')
            """)
    void finish(@Param("id") String id, @Param("taskId") String taskId, @Param("status") String status,
                @Param("goalsJson") String goalsJson, @Param("errorMessage") String errorMessage,
                @Param("now") OffsetDateTime now);

    @Select("SELECT * FROM semester_weeks WHERE course_id = #{courseId} ORDER BY week_no")
    List<Week> weeks(String courseId);

    @Select("SELECT * FROM semester_weeks WHERE course_id = #{courseId} AND week_no = #{weekNo}")
    Week week(@Param("courseId") String courseId, @Param("weekNo") int weekNo);

    @Select("SELECT topic FROM semester_weeks WHERE course_id = #{courseId} AND week_no = #{weekNo}")
    String topic(@Param("courseId") String courseId, @Param("weekNo") int weekNo);

    @Select("SELECT * FROM semester_weeks WHERE project_id = #{projectId}")
    Week findByProject(String projectId);

    @Select("SELECT * FROM semester_weeks WHERE project_id = #{projectId} FOR UPDATE")
    Week lockByProject(String projectId);

    @Insert("""
            INSERT INTO semester_weeks (course_id, week_no, topic, outline_json)
            VALUES (#{courseId}, #{weekNo}, #{topic}, #{outlineJson})
            """)
    void insertWeek(Week week);

    @Update("""
            UPDATE semester_weeks SET project_id = #{projectId}
            WHERE course_id = #{courseId} AND week_no = #{weekNo}
            """)
    void linkProject(@Param("courseId") String courseId, @Param("weekNo") int weekNo,
                     @Param("projectId") String projectId);

    @Update("""
            UPDATE semester_weeks SET outline_json = #{outlineJson}, outline_revision = outline_revision + 1
            WHERE course_id = #{courseId} AND week_no = #{weekNo}
            """)
    void saveOutline(@Param("courseId") String courseId, @Param("weekNo") int weekNo,
                     @Param("outlineJson") String outlineJson);

    @Update("UPDATE semester_courses SET library_project_id = #{projectId} WHERE id = #{courseId}")
    void linkLibrary(@Param("courseId") String courseId, @Param("projectId") String projectId);

    @Select("""
            SELECT c.library_project_id, w.topic, w.outline_json
            FROM semester_weeks w JOIN semester_courses c ON c.id = w.course_id
            JOIN projects p ON p.id = c.library_project_id AND p.deleted = false
            WHERE w.project_id = #{projectId}
            """)
    LessonLibrary libraryForLesson(String projectId);
}
