package com.teachingagent.generation.controller;

import com.teachingagent.common.api.ApiResponse;
import com.teachingagent.common.pagination.PageResult;
import com.teachingagent.common.trace.TraceIdContext;
import com.teachingagent.generation.dto.GenerationSourceUploadRequest;
import com.teachingagent.generation.dto.GenerationSourceVO;
import com.teachingagent.generation.service.GenerationSourceService;
import com.teachingagent.material.dto.AccessLinkVO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@Validated
public class GenerationSourceController {

    private final GenerationSourceService generationSourceService;

    public GenerationSourceController(GenerationSourceService generationSourceService) {
        this.generationSourceService = generationSourceService;
    }

    @PostMapping(value = "/generation-jobs/{generationJobId}/sources", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<GenerationSourceVO>> uploadGenerationSource(@PathVariable String generationJobId,
                                                                                  @ModelAttribute @Valid GenerationSourceUploadRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(TraceIdContext.get(), generationSourceService.upload(generationJobId, request)));
    }

    @GetMapping("/generation-jobs/{generationJobId}/sources")
    public ApiResponse<PageResult<GenerationSourceVO>> listGenerationSources(@PathVariable String generationJobId,
                                                                             @RequestParam(defaultValue = "1") @Min(1) int page,
                                                                             @RequestParam(defaultValue = "10") @Min(1) @Max(100) int pageSize) {
        return ApiResponse.success(TraceIdContext.get(), generationSourceService.listByGenerationJob(generationJobId, page, pageSize));
    }

    @GetMapping("/generation-sources/{generationSourceId}")
    public ApiResponse<GenerationSourceVO> getGenerationSource(@PathVariable String generationSourceId) {
        return ApiResponse.success(TraceIdContext.get(), generationSourceService.get(generationSourceId));
    }

    @GetMapping("/generation-sources/{generationSourceId}/access-link")
    public ApiResponse<AccessLinkVO> getGenerationSourceAccessLink(@PathVariable String generationSourceId) {
        return ApiResponse.success(TraceIdContext.get(), generationSourceService.getAccessLink(generationSourceId));
    }
}
