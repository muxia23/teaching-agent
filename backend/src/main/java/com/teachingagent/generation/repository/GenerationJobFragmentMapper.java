package com.teachingagent.generation.repository;

import com.teachingagent.generation.entity.GenerationJobFragmentEntity;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface GenerationJobFragmentMapper {

    @Insert("""
            INSERT INTO generation_job_fragments (id, generation_job_id, fragment_id, sequence_no, created_at)
            VALUES (#{id}, #{generationJobId}, #{fragmentId}, #{sequenceNo}, #{createdAt})
            """)
    int insert(GenerationJobFragmentEntity entity);

    @Delete("DELETE FROM generation_job_fragments WHERE generation_job_id = #{generationJobId}")
    int deleteByGenerationJobId(@Param("generationJobId") String generationJobId);

    @Select("SELECT fragment_id FROM generation_job_fragments WHERE generation_job_id = #{generationJobId} ORDER BY sequence_no ASC")
    List<String> listFragmentIdsByGenerationJobId(@Param("generationJobId") String generationJobId);
}
