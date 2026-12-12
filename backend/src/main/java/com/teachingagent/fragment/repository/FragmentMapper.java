package com.teachingagent.fragment.repository;

import com.teachingagent.fragment.entity.FragmentEntity;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface FragmentMapper {

    @Insert("""
            INSERT INTO fragments (
              id, project_id, material_id, parse_job_id, source_type, sequence_no, content_summary, anchor_json, token_count,
              material_title, fragment_type, anchor_type, location_label,
              page_number, paragraph_index, heading_level, slide_number, block_index,
              timestamp_start_ms, timestamp_end_ms, snippet, score, content_text, keywords,
              speaker, ocr_confidence, metadata_language, created_at, updated_at
            ) VALUES (
              #{id}, #{projectId}, #{materialId}, #{parseJobId}, #{sourceType}, #{sequenceNo}, #{contentSummary}, #{anchorJson}, #{tokenCount},
              #{materialTitle}, #{fragmentType}, #{anchorType}, #{locationLabel},
              #{pageNumber}, #{paragraphIndex}, #{headingLevel}, #{slideNumber}, #{blockIndex},
              #{timestampStartMs}, #{timestampEndMs}, #{snippet}, #{score}, #{contentText}, #{keywords},
              #{speaker}, #{ocrConfidence}, #{metadataLanguage}, #{createdAt}, #{updatedAt}
            )
            """)
    int insert(FragmentEntity entity);

    @Select("""
            <script>
            SELECT * FROM fragments
            WHERE project_id = #{projectId}
            <if test='keyword != null and keyword != ""'>
              AND (snippet LIKE CONCAT('%', #{keyword}, '%') OR content_text LIKE CONCAT('%', #{keyword}, '%'))
            </if>
            <if test='materialId != null and materialId != ""'>
              AND material_id = #{materialId}
            </if>
            <if test='sourceType != null and sourceType != ""'>
              AND source_type = #{sourceType}
            </if>
            <if test='fragmentType != null and fragmentType != ""'>
              AND fragment_type = #{fragmentType}
            </if>
            <if test='anchorType != null and anchorType != ""'>
              AND anchor_type = #{anchorType}
            </if>
            ORDER BY created_at ${sortDirection}, sequence_no ${sortDirection}, id ${sortDirection}
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<FragmentEntity> list(@Param("projectId") String projectId,
                              @Param("keyword") String keyword,
                              @Param("materialId") String materialId,
                              @Param("sourceType") String sourceType,
                              @Param("fragmentType") String fragmentType,
                              @Param("anchorType") String anchorType,
                              @Param("sortDirection") String sortDirection,
                              @Param("limit") int limit,
                              @Param("offset") int offset);

    @Select("""
            <script>
            SELECT count(*) FROM fragments
            WHERE project_id = #{projectId}
            <if test='keyword != null and keyword != ""'>
              AND (snippet LIKE CONCAT('%', #{keyword}, '%') OR content_text LIKE CONCAT('%', #{keyword}, '%'))
            </if>
            <if test='materialId != null and materialId != ""'>
              AND material_id = #{materialId}
            </if>
            <if test='sourceType != null and sourceType != ""'>
              AND source_type = #{sourceType}
            </if>
            <if test='fragmentType != null and fragmentType != ""'>
              AND fragment_type = #{fragmentType}
            </if>
            <if test='anchorType != null and anchorType != ""'>
              AND anchor_type = #{anchorType}
            </if>
            </script>
            """)
    long count(@Param("projectId") String projectId,
               @Param("keyword") String keyword,
               @Param("materialId") String materialId,
               @Param("sourceType") String sourceType,
               @Param("fragmentType") String fragmentType,
               @Param("anchorType") String anchorType);

    @Select("SELECT * FROM fragments WHERE id = #{id}")
    FragmentEntity findById(@Param("id") String id);

    @Delete("DELETE FROM fragments WHERE parse_job_id = #{parseJobId}")
    int deleteByParseJobId(@Param("parseJobId") String parseJobId);

    @Select("SELECT * FROM fragments WHERE parse_job_id = #{parseJobId}")
    List<FragmentEntity> listByParseJobId(@Param("parseJobId") String parseJobId);

    @Select("SELECT count(*) FROM fragments WHERE parse_job_id = #{parseJobId}")
    long countByParseJobId(@Param("parseJobId") String parseJobId);

    @Select("""
            <script>
            SELECT * FROM fragments
            WHERE material_id IN
            <foreach collection='materialIds' item='materialId' open='(' separator=',' close=')'>
                #{materialId}
            </foreach>
            </script>
            """)
    List<FragmentEntity> listByMaterialIds(@Param("materialIds") List<String> materialIds);

    @Delete("""
            <script>
            DELETE FROM fragments
            WHERE material_id IN
            <foreach collection='materialIds' item='materialId' open='(' separator=',' close=')'>
                #{materialId}
            </foreach>
            </script>
            """)
    int deleteByMaterialIds(@Param("materialIds") List<String> materialIds);

    @Select("SELECT count(*) FROM fragments WHERE material_id = #{materialId}")
    long countByMaterialId(@Param("materialId") String materialId);

    @Select("""
            <script>
            SELECT * FROM fragments
            WHERE project_id = #{projectId}
            ORDER BY created_at DESC, sequence_no DESC, id DESC
            LIMIT #{limit}
            </script>
            """)
    List<FragmentEntity> listLatestByProject(@Param("projectId") String projectId, @Param("limit") int limit);

    @Select("""
            <script>
            SELECT * FROM fragments
            WHERE id IN
            <foreach collection='ids' item='id' open='(' separator=',' close=')'>
                #{id}
            </foreach>
            </script>
            """)
    List<FragmentEntity> findByIds(@Param("ids") List<String> ids);

    @Select("""
            <script>
            SELECT * FROM fragments
            WHERE project_id = #{projectId}
            <if test='keyword != null and keyword != ""'>
              AND (snippet LIKE CONCAT('%', #{keyword}, '%') OR content_text LIKE CONCAT('%', #{keyword}, '%'))
            </if>
            <if test='materialIds != null and materialIds.size() > 0'>
              AND material_id IN
              <foreach collection='materialIds' item='materialId' open='(' separator=',' close=')'>
                #{materialId}
              </foreach>
            </if>
            ORDER BY created_at ${sortDirection}, sequence_no ${sortDirection}, id ${sortDirection}
            LIMIT #{limit}
            </script>
            """)
    List<FragmentEntity> searchForSelection(@Param("projectId") String projectId,
                                            @Param("keyword") String keyword,
                                            @Param("materialIds") List<String> materialIds,
                                            @Param("sortDirection") String sortDirection,
                                            @Param("limit") int limit);

    @Select("""
            <script>
            SELECT * FROM fragments
            WHERE project_id = #{projectId}
              AND (
              <foreach collection='terms' item='term' separator=' OR '>
                LOWER(snippet) LIKE CONCAT('%', #{term}, '%') OR LOWER(content_text) LIKE CONCAT('%', #{term}, '%')
              </foreach>
              )
            ORDER BY created_at DESC, sequence_no ASC, id ASC
            LIMIT #{limit}
            </script>
            """)
    List<FragmentEntity> searchAnyTerm(@Param("projectId") String projectId,
                                       @Param("terms") List<String> terms,
                                       @Param("limit") int limit);
}
