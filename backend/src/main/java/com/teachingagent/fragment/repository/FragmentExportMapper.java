package com.teachingagent.fragment.repository;

import com.teachingagent.fragment.entity.FragmentEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface FragmentExportMapper {

    @Select("""
            <script>
            SELECT * FROM fragments
            WHERE project_id = #{projectId}
            <if test='materialIds != null and materialIds.size() > 0'>
              AND material_id IN
              <foreach collection='materialIds' item='materialId' open='(' separator=',' close=')'>
                #{materialId}
              </foreach>
            </if>
            <if test='fragmentIds != null and fragmentIds.size() > 0'>
              AND id IN
              <foreach collection='fragmentIds' item='fragmentId' open='(' separator=',' close=')'>
                #{fragmentId}
              </foreach>
            </if>
            ORDER BY material_id ASC, sequence_no ASC, created_at ASC, id ASC
            </script>
            """)
    List<FragmentEntity> listForExport(@Param("projectId") String projectId,
                                       @Param("materialIds") List<String> materialIds,
                                       @Param("fragmentIds") List<String> fragmentIds);
}
