package com.teachingagent.fragment.controller;

import com.teachingagent.common.api.ApiResponse;
import com.teachingagent.common.trace.TraceIdContext;
import com.teachingagent.fragment.dto.FragmentExportRequest;
import com.teachingagent.fragment.dto.FragmentExportVO;
import com.teachingagent.fragment.service.FragmentExportService;
import jakarta.validation.Valid;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
public class FragmentExportController {

    private final FragmentExportService fragmentExportService;

    public FragmentExportController(FragmentExportService fragmentExportService) {
        this.fragmentExportService = fragmentExportService;
    }

    @PostMapping("/projects/{projectId}/fragments/export")
    public ApiResponse<FragmentExportVO> exportProjectFragments(@PathVariable String projectId,
                                                                @RequestBody @Valid FragmentExportRequest request) {
        return ApiResponse.success(TraceIdContext.get(), fragmentExportService.export(projectId, request));
    }
}
