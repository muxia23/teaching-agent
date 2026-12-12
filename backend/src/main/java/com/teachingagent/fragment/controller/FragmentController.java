package com.teachingagent.fragment.controller;

import com.teachingagent.common.api.ApiResponse;
import com.teachingagent.common.pagination.PageResult;
import com.teachingagent.common.trace.TraceIdContext;
import com.teachingagent.fragment.dto.FragmentDetailVO;
import com.teachingagent.fragment.dto.FragmentSummaryVO;
import com.teachingagent.fragment.service.FragmentService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
public class FragmentController {

    private final FragmentService fragmentService;

    public FragmentController(FragmentService fragmentService) {
        this.fragmentService = fragmentService;
    }
    //分页查询资料片段
    @GetMapping("/projects/{projectId}/fragments")
    public ApiResponse<PageResult<FragmentSummaryVO>> searchProjectFragments(@PathVariable String projectId,
                                                                             @RequestParam(defaultValue = "1") @Min(1) int page,
                                                                             @RequestParam(defaultValue = "10") @Min(1) @Max(100) int pageSize,
                                                                             @RequestParam(defaultValue = "DESC") String sortDirection,
                                                                             @RequestParam(required = false) String keyword,
                                                                             @RequestParam(required = false) String materialId,
                                                                             @RequestParam(required = false) String fragmentType,
                                                                             @RequestParam(required = false) String anchorType) {
        return ApiResponse.success(TraceIdContext.get(),
                fragmentService.searchByProject(projectId, page, pageSize, sortDirection, keyword, materialId, fragmentType, anchorType));
    }
    //查询片段详情
    @GetMapping("/fragments/{fragmentId}")
    public ApiResponse<FragmentDetailVO> getFragment(@PathVariable String fragmentId) {
        return ApiResponse.success(TraceIdContext.get(), fragmentService.get(fragmentId));
    }
}
