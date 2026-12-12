package com.teachingagent.generation.service;

import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import org.springframework.stereotype.Service;

import java.util.List;

/** Slides of a deck as they are written, so the lesson page can show them before the PPTX exists. */
@Service
public class SlideProgressService {


    public record Progress(int total, int written, List<SlideProgressMapper.Row> slides) {}

    private final SlideProgressMapper mapper;
    private final GenerationJobService jobs;

    public SlideProgressService(SlideProgressMapper mapper, GenerationJobService jobs) {
        this.mapper = mapper;
        this.jobs = jobs;
    }

    public Progress progress(String jobId) {
        jobs.requireReadableJob(jobId);
        List<SlideProgressMapper.Row> rows = mapper.list(jobId);
        int written = (int) rows.stream().filter(row -> !"PENDING".equals(row.status())).count();
        return new Progress(rows.size(), written, rows);
    }

    public SlideProgressMapper.Preview preview(String jobId, int index) {
        jobs.requireReadableJob(jobId);
        SlideProgressMapper.Preview preview = mapper.preview(jobId, index);
        if (preview == null) {
            throw new AppException(ErrorCode.GENERATION_JOB_NOT_FOUND, "This slide is not planned yet.");
        }
        return preview;
    }

}
