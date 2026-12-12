package com.teachingagent.generation.service;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.OffsetDateTime;
import java.util.List;

@Mapper
public interface SlideProgressMapper {

    /** One planned slide of a running or finished job; status is PENDING, DONE or NEEDS_FIX. */
    record Row(int slideIndex, Integer keyPoint, String title, String status) {}

    record Preview(int slideIndex, String title, String status, String svg) {}

    @Delete("DELETE FROM generation_slide_progress WHERE job_id = #{jobId}")
    void clear(String jobId);

    @Insert("""
            INSERT INTO generation_slide_progress (job_id, slide_index, key_point, title, status, updated_at)
            VALUES (#{jobId}, #{index}, #{keyPoint}, #{title}, 'PENDING', #{now})
            """)
    void plan(@Param("jobId") String jobId, @Param("index") int index, @Param("keyPoint") Integer keyPoint,
              @Param("title") String title, @Param("now") OffsetDateTime now);

    @Update("""
            UPDATE generation_slide_progress SET title = #{title}, status = #{status}, svg = #{svg}, updated_at = #{now}
            WHERE job_id = #{jobId} AND slide_index = #{index}
            """)
    void finish(@Param("jobId") String jobId, @Param("index") int index, @Param("title") String title,
                @Param("status") String status, @Param("svg") String svg, @Param("now") OffsetDateTime now);

    @Select("""
            SELECT slide_index, key_point, title, status FROM generation_slide_progress
            WHERE job_id = #{jobId} ORDER BY slide_index
            """)
    List<Row> list(String jobId);

    @Select("""
            SELECT slide_index, title, status, svg FROM generation_slide_progress
            WHERE job_id = #{jobId} AND slide_index = #{index}
            """)
    Preview preview(@Param("jobId") String jobId, @Param("index") int index);
}
