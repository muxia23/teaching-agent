package com.teachingagent.material.repository;

import com.teachingagent.material.entity.MaterialEntity;
import org.apache.ibatis.annotations.*;

import java.time.OffsetDateTime;
import java.util.List;

@Mapper
public interface MaterialMapper {

    @Select("""
            <script>
            SELECT * FROM materials
            WHERE deleted = false AND project_id = #{projectId}
            <if test='keyword != null and keyword != ""'>
              AND (title LIKE CONCAT('%', #{keyword}, '%') OR original_file_name LIKE CONCAT('%', #{keyword}, '%'))
            </if>
            <if test='fileType != null and fileType != ""'>
              AND file_type = #{fileType}
            </if>
            <if test='parseStatus != null and parseStatus != ""'>
              AND parse_status = #{parseStatus}
            </if>
            ORDER BY created_at ${sortDirection}
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<MaterialEntity> listByProject(@Param("projectId") String projectId,
                                       @Param("keyword") String keyword,
                                       @Param("fileType") String fileType,
                                       @Param("parseStatus") String parseStatus,
                                       @Param("sortDirection") String sortDirection,
                                       @Param("limit") int limit,
                                       @Param("offset") int offset);

    @Select("""
            <script>
            SELECT count(*) FROM materials
            WHERE deleted = false AND project_id = #{projectId}
            <if test='keyword != null and keyword != ""'>
              AND (title LIKE CONCAT('%', #{keyword}, '%') OR original_file_name LIKE CONCAT('%', #{keyword}, '%'))
            </if>
            <if test='fileType != null and fileType != ""'>
              AND file_type = #{fileType}
            </if>
            <if test='parseStatus != null and parseStatus != ""'>
              AND parse_status = #{parseStatus}
            </if>
            </script>
            """)
    long countByProject(@Param("projectId") String projectId,
                        @Param("keyword") String keyword,
                        @Param("fileType") String fileType,
                        @Param("parseStatus") String parseStatus);

    @Select("SELECT * FROM materials WHERE id = #{id} AND deleted = false")
    MaterialEntity findById(@Param("id") String id);

    @Select("""
            <script>
            SELECT * FROM materials
            WHERE deleted = false
              AND id IN
              <foreach collection='ids' item='id' open='(' separator=',' close=')'>
                #{id}
              </foreach>
            </script>
            """)
    List<MaterialEntity> findByIds(@Param("ids") List<String> ids);

    @Insert("""
            INSERT INTO materials (
              id, project_id, uploaded_by, material_type, file_name, title, original_file_name, file_type, mime_type, file_size, language, parse_status,
              upload_status, storage_provider, storage_key, storage_path, version_label, tags, description, latest_parse_job_id, latest_parsed_at,
              checksum, page_count, slide_count, duration_seconds, detected_language, created_at, updated_at, deleted
            ) VALUES (
              #{id}, #{projectId}, #{uploadedBy}, #{materialType}, #{fileName}, #{title}, #{originalFileName}, #{fileType}, #{mimeType}, #{fileSize}, #{language}, #{parseStatus},
              #{uploadStatus}, #{storageProvider}, #{storageKey}, #{storagePath}, #{versionLabel}, #{tags}, #{description}, #{latestParseJobId}, #{latestParsedAt},
              #{checksum}, #{pageCount}, #{slideCount}, #{durationSeconds}, #{detectedLanguage}, #{createdAt}, #{updatedAt}, #{deleted}
            )
            """)
    int insert(MaterialEntity entity);

    @Update("""
            <script>
            UPDATE materials
            <set>
              <if test='title != null'>title = #{title},</if>
              <if test='description != null'>description = #{description},</if>
              <if test='language != null'>language = #{language},</if>
              <if test='versionLabel != null'>version_label = #{versionLabel},</if>
              <if test='tags != null'>tags = #{tags},</if>
              <if test='parseStatus != null'>parse_status = #{parseStatus},</if>
              <if test='uploadStatus != null'>upload_status = #{uploadStatus},</if>
              <if test='latestParseJobId != null'>latest_parse_job_id = #{latestParseJobId},</if>
              <if test='latestParsedAt != null'>latest_parsed_at = #{latestParsedAt},</if>
              <if test='storageProvider != null'>storage_provider = #{storageProvider},</if>
              <if test='storageKey != null'>storage_key = #{storageKey},</if>
              <if test='storagePath != null'>storage_path = #{storagePath},</if>
              <if test='durationSeconds != null'>duration_seconds = #{durationSeconds},</if>
              updated_at = #{updatedAt}
            </set>
            WHERE id = #{id} AND deleted = false
            </script>
            """)
    int update(MaterialEntity entity);

    @Update("UPDATE materials SET deleted = true, updated_at = #{updatedAt} WHERE id = #{id} AND deleted = false")
    int delete(@Param("id") String id, @Param("updatedAt") OffsetDateTime updatedAt);
}
