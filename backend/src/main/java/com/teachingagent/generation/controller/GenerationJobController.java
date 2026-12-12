package com.teachingagent.generation.controller;

import com.teachingagent.common.api.ApiResponse;
import com.teachingagent.common.pagination.PageResult;
import com.teachingagent.common.trace.TraceIdContext;
import com.teachingagent.generation.dto.GenerationJobCreateRequest;
import com.teachingagent.generation.dto.GenerationJobUpdateRequest;
import com.teachingagent.generation.dto.GenerationJobVO;
import com.teachingagent.generation.service.GenerationJobService;
import com.teachingagent.generation.service.SlideProgressMapper;
import com.teachingagent.generation.service.SlideProgressService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@Validated
public class GenerationJobController {

    private final GenerationJobService generationJobService;
    private final SlideProgressService slideProgressService;

    public GenerationJobController(GenerationJobService generationJobService,
                                   SlideProgressService slideProgressService) {
        this.generationJobService = generationJobService;
        this.slideProgressService = slideProgressService;
    }

    /** Slides of a slide deck job as they are written: planned slides are PENDING until done. */
    @GetMapping("/generation-jobs/{generationJobId}/slides")
    public ApiResponse<SlideProgressService.Progress> slideProgress(@PathVariable String generationJobId) {
        return ApiResponse.success(TraceIdContext.get(), slideProgressService.progress(generationJobId));
    }

    /** One written slide with its preview SVG (null until it is written or when no preview was drawn). */
    @GetMapping("/generation-jobs/{generationJobId}/slides/{index}")
    public ApiResponse<SlideProgressMapper.Preview> slidePreview(@PathVariable String generationJobId,
                                                                 @PathVariable int index) {
        return ApiResponse.success(TraceIdContext.get(), slideProgressService.preview(generationJobId, index));
    }
    //分页查询生成任务
    @GetMapping("/projects/{projectId}/generation-jobs")
    public ApiResponse<PageResult<GenerationJobVO>> listProjectGenerationJobs(@PathVariable String projectId,
                                                                               @RequestParam(defaultValue = "1") @Min(1) int page,
                                                                               @RequestParam(defaultValue = "10") @Min(1) @Max(100) int pageSize,
                                                                               @RequestParam(defaultValue = "DESC") String sortDirection,
                                                                               @RequestParam(required = false) String status,
                                                                               @RequestParam(required = false) String jobType,
                                                                               @RequestParam(required = false) String outputType) {
        return ApiResponse.success(TraceIdContext.get(),
                generationJobService.list(projectId, page, pageSize, sortDirection, status, jobType, outputType));
    }
    //创建生成任务
    @PostMapping("/projects/{projectId}/generation-jobs")
    public ResponseEntity<ApiResponse<GenerationJobVO>> createProjectGenerationJob(@PathVariable String projectId,
                                                                                    @RequestBody @Valid GenerationJobCreateRequest request) {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResponse.success(TraceIdContext.get(), generationJobService.create(projectId, request)));
    }
    //查询生成任务详情
    @GetMapping("/generation-jobs/{generationJobId}")
    public ApiResponse<GenerationJobVO> getGenerationJob(@PathVariable String generationJobId) {
        return ApiResponse.success(TraceIdContext.get(), generationJobService.get(generationJobId));
    }
    //更新生成任务状态
    @PatchMapping("/generation-jobs/{generationJobId}")
    public ApiResponse<GenerationJobVO> updateGenerationJob(@PathVariable String generationJobId,
                                                            @RequestBody @Valid GenerationJobUpdateRequest request) {
        return ApiResponse.success(TraceIdContext.get(), generationJobService.update(generationJobId, request));
    }
}
