package com.teachingagent.moodle.controller;

import com.teachingagent.common.api.ApiResponse;
import com.teachingagent.common.trace.TraceIdContext;
import com.teachingagent.moodle.dto.MoodlePublicationVO;
import com.teachingagent.moodle.service.MoodlePublishService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MoodlePublicationController {

    private final MoodlePublishService moodlePublishService;

    public MoodlePublicationController(MoodlePublishService moodlePublishService) {
        this.moodlePublishService = moodlePublishService;
    }

    @GetMapping("/projects/{projectId}/moodle-publications")
    public ApiResponse<MoodlePublicationVO> latest(@PathVariable String projectId) {
        return ApiResponse.success(TraceIdContext.get(), moodlePublishService.latest(projectId));
    }

    @PostMapping("/projects/{projectId}/moodle-publications")
    public ApiResponse<MoodlePublicationVO> publish(@PathVariable String projectId) {
        return ApiResponse.success(TraceIdContext.get(), moodlePublishService.publish(projectId));
    }
}
