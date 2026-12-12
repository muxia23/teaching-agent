package com.teachingagent.project.repository;

import com.teachingagent.project.entity.ProjectEntity;
import org.apache.ibatis.annotations.*;

import java.time.OffsetDateTime;
import java.util.List;

@Mapper
public interface ProjectMapper {

    @Select("""
            <script>
            SELECT * FROM projects
            WHERE deleted = false
            AND NOT EXISTS (SELECT 1 FROM semester_courses sc WHERE sc.library_project_id = projects.id)
            <choose>
              <when test='scope == "MINE"'>
                AND owner_id = #{currentUserId}
              </when>
              <when test='scope == "SHARED"'>
                AND visibility = 'SHARED'
                AND organization_id IS NOT NULL
                AND EXISTS (
                  SELECT 1 FROM organization_members om
                  WHERE om.organization_id = projects.organization_id
                    AND om.user_id = #{currentUserId}
                )
              </when>
              <otherwise>
                AND (
                  owner_id = #{currentUserId}
                  OR (
                    visibility = 'SHARED'
                    AND organization_id IS NOT NULL
                    AND EXISTS (
                      SELECT 1 FROM organization_members om
                      WHERE om.organization_id = projects.organization_id
                        AND om.user_id = #{currentUserId}
                    )
                  )
                )
              </otherwise>
            </choose>
            <if test='organizationId != null and organizationId != ""'>
              AND organization_id = #{organizationId}
            </if>
            <if test='keyword != null and keyword != ""'>
              AND (name LIKE CONCAT('%', #{keyword}, '%') OR description LIKE CONCAT('%', #{keyword}, '%'))
            </if>
            <if test='status != null and status != ""'>
              AND status = #{status}
            </if>
            <if test='subject != null and subject != ""'>
              AND subject = #{subject}
            </if>
            <if test='gradeLevel != null and gradeLevel != ""'>
              AND grade_level = #{gradeLevel}
            </if>
            ORDER BY created_at ${sortDirection}, id ${sortDirection}
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<ProjectEntity> list(@Param("keyword") String keyword,
                             @Param("status") String status,
                             @Param("subject") String subject,
                             @Param("gradeLevel") String gradeLevel,
                             @Param("organizationId") String organizationId,
                             @Param("currentUserId") String currentUserId,
                             @Param("scope") String scope,
                             @Param("sortDirection") String sortDirection,
                             @Param("limit") int limit,
                             @Param("offset") int offset);

    @Select("""
            <script>
            SELECT count(*) FROM projects
            WHERE deleted = false
            AND NOT EXISTS (SELECT 1 FROM semester_courses sc WHERE sc.library_project_id = projects.id)
            <choose>
              <when test='scope == "MINE"'>
                AND owner_id = #{currentUserId}
              </when>
              <when test='scope == "SHARED"'>
                AND visibility = 'SHARED'
                AND organization_id IS NOT NULL
                AND EXISTS (
                  SELECT 1 FROM organization_members om
                  WHERE om.organization_id = projects.organization_id
                    AND om.user_id = #{currentUserId}
                )
              </when>
              <otherwise>
                AND (
                  owner_id = #{currentUserId}
                  OR (
                    visibility = 'SHARED'
                    AND organization_id IS NOT NULL
                    AND EXISTS (
                      SELECT 1 FROM organization_members om
                      WHERE om.organization_id = projects.organization_id
                        AND om.user_id = #{currentUserId}
                    )
                  )
                )
              </otherwise>
            </choose>
            <if test='organizationId != null and organizationId != ""'>
              AND organization_id = #{organizationId}
            </if>
            <if test='keyword != null and keyword != ""'>
              AND (name LIKE CONCAT('%', #{keyword}, '%') OR description LIKE CONCAT('%', #{keyword}, '%'))
            </if>
            <if test='status != null and status != ""'>
              AND status = #{status}
            </if>
            <if test='subject != null and subject != ""'>
              AND subject = #{subject}
            </if>
            <if test='gradeLevel != null and gradeLevel != ""'>
              AND grade_level = #{gradeLevel}
            </if>
            </script>
            """)
    long count(@Param("keyword") String keyword,
               @Param("status") String status,
               @Param("subject") String subject,
               @Param("gradeLevel") String gradeLevel,
               @Param("organizationId") String organizationId,
               @Param("currentUserId") String currentUserId,
               @Param("scope") String scope);

    @Select("SELECT * FROM projects WHERE id = #{id} AND deleted = false")
    ProjectEntity findById(@Param("id") String id);

    @Select("""
            SELECT count(*) FROM projects
            WHERE deleted = false AND owner_id = #{ownerId} AND name = #{name}
            """)
    long countByOwnerAndName(@Param("ownerId") String ownerId, @Param("name") String name);

    @Select("""
            SELECT count(*) FROM projects
            WHERE deleted = false
              AND organization_id = #{organizationId}
              AND owner_id = #{ownerId}
            """)
    long countByOrganizationIdAndOwnerId(@Param("organizationId") String organizationId,
                                         @Param("ownerId") String ownerId);

    @Select("""
            SELECT count(*) FROM parse_jobs
            WHERE project_id = #{projectId} AND status IN ('PENDING', 'RUNNING')
            """)
    long countRunningParseJobs(@Param("projectId") String projectId);

    @Insert("""
            INSERT INTO projects (
              id, name, subject, grade_level, semester, chapter_title, description, status, tags, owner_id, organization_id, visibility,
              material_count, parsed_material_count, fragment_count, parse_job_count, generation_job_count,
              artifact_count, interactive_resource_count, created_at, updated_at, deleted
            ) VALUES (
              #{id}, #{name}, #{subject}, #{gradeLevel}, #{semester}, #{chapterTitle}, #{description}, #{status}, #{tags}, #{ownerId}, #{organizationId}, #{visibility},
              #{materialCount}, #{parsedMaterialCount}, #{fragmentCount}, #{parseJobCount}, #{generationJobCount},
              #{artifactCount}, #{interactiveResourceCount}, #{createdAt}, #{updatedAt}, #{deleted}
            )
            """)
    int insert(ProjectEntity entity);

    @Update("""
            <script>
            UPDATE projects
            <set>
              <if test='name != null'>name = #{name},</if>
              <if test='subject != null'>subject = #{subject},</if>
              <if test='gradeLevel != null'>grade_level = #{gradeLevel},</if>
              <if test='semester != null'>semester = #{semester},</if>
              <if test='chapterTitle != null'>chapter_title = #{chapterTitle},</if>
              <if test='description != null'>description = #{description},</if>
              <if test='status != null'>status = #{status},</if>
              <if test='tags != null'>tags = #{tags},</if>
              <if test='organizationId != null'>organization_id = #{organizationId},</if>
              <if test='visibility != null'>visibility = #{visibility},</if>
              updated_at = #{updatedAt}
            </set>
            WHERE id = #{id} AND deleted = false
            </script>
            """)
    int update(ProjectEntity entity);

    @Update("UPDATE projects SET deleted = true, updated_at = #{updatedAt} WHERE id = #{id} AND deleted = false")
    int delete(@Param("id") String id, @Param("updatedAt") OffsetDateTime updatedAt);

    @Update("""
            UPDATE projects
            SET interactive_resource_count = CASE
                    WHEN interactive_resource_count + #{delta} < 0 THEN 0
                    ELSE interactive_resource_count + #{delta}
                END,
                updated_at = #{updatedAt}
            WHERE id = #{id} AND deleted = false
            """)
    int adjustInteractiveResourceCount(@Param("id") String id,
                                       @Param("delta") int delta,
                                       @Param("updatedAt") OffsetDateTime updatedAt);

    @Update("""
            UPDATE projects
            SET material_count = #{materialCount},
                parsed_material_count = #{parsedMaterialCount},
                fragment_count = #{fragmentCount},
                parse_job_count = #{parseJobCount},
                updated_at = #{updatedAt}
            WHERE id = #{id} AND deleted = false
            """)
    int updateContentMetrics(@Param("id") String id,
                             @Param("materialCount") int materialCount,
                             @Param("parsedMaterialCount") int parsedMaterialCount,
                             @Param("fragmentCount") int fragmentCount,
                             @Param("parseJobCount") int parseJobCount,
                             @Param("updatedAt") OffsetDateTime updatedAt);
}
