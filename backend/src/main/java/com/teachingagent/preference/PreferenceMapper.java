package com.teachingagent.preference;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.OffsetDateTime;
import java.util.List;

@Mapper
public interface PreferenceMapper {

    /** A saved preference. {@code courseId} is null for all of the teacher's lessons. */
    record Preference(String id, String ownerId, String courseId, String category, String statement,
                      String sourceText, boolean active, int hits, OffsetDateTime createdAt,
                      OffsetDateTime updatedAt) {}

    /** A preference the judge model found in the teacher's words, waiting for the teacher. */
    record Candidate(String id, String ownerId, String courseId, String projectId, String category,
                     String statement, String sourceText, String relation, String relatedId, String status,
                     OffsetDateTime createdAt, OffsetDateTime resolvedAt) {}

    String PREFERENCE_COLUMNS = "id, owner_id, course_id, category, statement, source_text, active, hits, created_at, updated_at";
    String CANDIDATE_COLUMNS = "id, owner_id, course_id, project_id, category, statement, source_text, relation, "
            + "related_id, status, created_at, resolved_at";

    @Select("SELECT " + PREFERENCE_COLUMNS + " FROM teacher_preferences WHERE owner_id = #{ownerId} "
            + "ORDER BY updated_at DESC, id DESC")
    List<Preference> preferences(String ownerId);

    /** Active preferences for a lesson: this course's first, then all-lesson ones, newest first. */
    @Select("""
            SELECT id, owner_id, course_id, category, statement, source_text, active, hits, created_at, updated_at
            FROM teacher_preferences
            WHERE owner_id = #{ownerId} AND active = TRUE
              AND (course_id IS NULL OR course_id = #{courseId})
            ORDER BY CASE WHEN course_id IS NULL THEN 1 ELSE 0 END, updated_at DESC, id DESC
            LIMIT #{limit}
            """)
    List<Preference> forLesson(@Param("ownerId") String ownerId, @Param("courseId") String courseId,
                               @Param("limit") int limit);

    @Select("SELECT " + PREFERENCE_COLUMNS + " FROM teacher_preferences WHERE id = #{id} AND owner_id = #{ownerId}")
    Preference preference(@Param("id") String id, @Param("ownerId") String ownerId);

    @Insert("""
            INSERT INTO teacher_preferences (id, owner_id, course_id, category, statement, source_text, active, hits,
                created_at, updated_at)
            VALUES (#{id}, #{ownerId}, #{courseId}, #{category}, #{statement}, #{sourceText}, #{active}, #{hits},
                #{createdAt}, #{updatedAt})
            """)
    void insertPreference(Preference preference);

    @Update("""
            UPDATE teacher_preferences SET statement = #{statement}, active = #{active}, updated_at = #{now}
            WHERE id = #{id} AND owner_id = #{ownerId}
            """)
    void updatePreference(@Param("id") String id, @Param("ownerId") String ownerId,
                          @Param("statement") String statement, @Param("active") boolean active,
                          @Param("now") OffsetDateTime now);

    @Update("UPDATE teacher_preferences SET hits = hits + 1 WHERE id = #{id} AND owner_id = #{ownerId}")
    void addHit(@Param("id") String id, @Param("ownerId") String ownerId);

    @Update("UPDATE preference_candidates SET related_id = NULL, relation = 'NEW' WHERE related_id = #{id} AND owner_id = #{ownerId} AND status IN ('WATCHING', 'PENDING')")
    void detachCandidates(@Param("id") String id, @Param("ownerId") String ownerId);

    @Delete("DELETE FROM teacher_preferences WHERE id = #{id} AND owner_id = #{ownerId}")
    int deletePreference(@Param("id") String id, @Param("ownerId") String ownerId);

    @Select("SELECT " + CANDIDATE_COLUMNS + " FROM preference_candidates WHERE owner_id = #{ownerId} "
            + "AND status IN ('WATCHING', 'PENDING') ORDER BY created_at DESC, id DESC")
    List<Candidate> openCandidates(String ownerId);

    @Select("SELECT " + CANDIDATE_COLUMNS + " FROM preference_candidates WHERE id = #{id} AND owner_id = #{ownerId} FOR UPDATE")
    Candidate lockCandidate(@Param("id") String id, @Param("ownerId") String ownerId);

    @Insert("""
            INSERT INTO preference_candidates (id, owner_id, course_id, project_id, category, statement, source_text,
                relation, related_id, status, created_at)
            VALUES (#{id}, #{ownerId}, #{courseId}, #{projectId}, #{category}, #{statement}, #{sourceText},
                #{relation}, #{relatedId}, #{status}, #{createdAt})
            """)
    void insertCandidate(Candidate candidate);

    @Update("""
            UPDATE preference_candidates SET status = #{status}, resolved_at = #{resolvedAt}
            WHERE id = #{id} AND owner_id = #{ownerId}
            """)
    void setCandidateStatus(@Param("id") String id, @Param("ownerId") String ownerId,
                            @Param("status") String status, @Param("resolvedAt") OffsetDateTime resolvedAt);
}
