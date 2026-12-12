package com.teachingagent.parse.controller;

import com.teachingagent.common.api.ApiResponse;
import com.teachingagent.common.pagination.PageResult;
import com.teachingagent.common.trace.TraceIdContext;
import com.teachingagent.parse.dto.ParseJobCreateRequest;
import com.teachingagent.parse.dto.ParseJobUpdateRequest;
import com.teachingagent.parse.dto.ParseJobVO;
import com.teachingagent.parse.service.ParseJobService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@Validated
public class ParseJobController {

    private final ParseJobService parseJobService;

    public ParseJobController(ParseJobService parseJobService) {
        this.parseJobService = parseJobService;
    }
    //分页查询解析任务
    @GetMapping("/projects/{projectId}/parse-jobs")
    public ApiResponse<PageResult<ParseJobVO>> listProjectParseJobs(@PathVariable String projectId,
                                                                    @RequestParam(defaultValue = "1") @Min(1) int page,
                                                                    @RequestParam(defaultValue = "10") @Min(1) @Max(100) int pageSize,
                                                                    @RequestParam(defaultValue = "DESC") String sortDirection,
                                                                    @RequestParam(required = false) String status,
                                                                    @RequestParam(required = false) String materialId) {
        return ApiResponse.success(TraceIdContext.get(),
                parseJobService.list(projectId, page, pageSize, sortDirection, status, materialId));
    }
    //创建解析任务
    @PostMapping("/projects/{projectId}/parse-jobs")
    public ResponseEntity<ApiResponse<ParseJobVO>> createParseJob(@PathVariable String projectId,
                                                                   @RequestBody @Valid ParseJobCreateRequest request) {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResponse.success(TraceIdContext.get(), parseJobService.create(projectId, request)));
    }
    //查询解析任务详情
    @GetMapping("/parse-jobs/{parseJobId}")
    public ApiResponse<ParseJobVO> getParseJob(@PathVariable String parseJobId) {
        return ApiResponse.success(TraceIdContext.get(), parseJobService.get(parseJobId));
    }
    //更新解析任务状态
    @PatchMapping("/parse-jobs/{parseJobId}")
    public ApiResponse<ParseJobVO> updateParseJob(@PathVariable String parseJobId,
                                                  @RequestBody @Valid ParseJobUpdateRequest request) {
        return ApiResponse.success(TraceIdContext.get(), parseJobService.update(parseJobId, request));
    }
}
