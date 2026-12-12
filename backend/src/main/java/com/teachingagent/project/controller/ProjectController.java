package com.teachingagent.project.controller;

import com.teachingagent.common.api.ApiResponse;
import com.teachingagent.common.pagination.PageResult;
import com.teachingagent.common.trace.TraceIdContext;
import com.teachingagent.project.dto.ProjectCreateRequest;
import com.teachingagent.project.dto.ProjectUpdateRequest;
import com.teachingagent.project.dto.ProjectVO;
import com.teachingagent.project.service.ProjectService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@Validated
public class ProjectController {

    private final ProjectService projectService;

    public ProjectController(ProjectService projectService) {
        this.projectService = projectService;
    }
    //分页查询项目
    @GetMapping("/projects")
    public ApiResponse<PageResult<ProjectVO>> listProjects(@RequestParam(defaultValue = "1") @Min(1) int page,
                                                           @RequestParam(defaultValue = "10") @Min(1) @Max(100) int pageSize,
                                                           @RequestParam(defaultValue = "DESC") String sortDirection,
                                                           @RequestParam(required = false) String keyword,
                                                           @RequestParam(required = false) String status,
                                                           @RequestParam(required = false) String subject,
                                                           @RequestParam(required = false) String gradeLevel,
                                                           @RequestParam(required = false) String organizationId,
                                                           @RequestParam(required = false) String scope) {
        return ApiResponse.success(TraceIdContext.get(),
                projectService.list(page, pageSize, sortDirection, keyword, status, subject, gradeLevel, organizationId, scope));
    }
    //创建项目
    @PostMapping("/projects")
    public ResponseEntity<ApiResponse<ProjectVO>> createProject(@RequestBody @Valid ProjectCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(TraceIdContext.get(), projectService.create(request)));
    }
    //查询项目详情
    @GetMapping("/projects/{projectId}")
    public ApiResponse<ProjectVO> getProject(@PathVariable String projectId) {
        return ApiResponse.success(TraceIdContext.get(), projectService.get(projectId));
    }
    //更新项目
    @PatchMapping("/projects/{projectId}")
    public ApiResponse<ProjectVO> updateProject(@PathVariable String projectId,
                                                @RequestBody @Valid ProjectUpdateRequest request) {
        return ApiResponse.success(TraceIdContext.get(), projectService.update(projectId, request));
    }
    //删除项目
    @DeleteMapping("/projects/{projectId}")
    public ResponseEntity<Void> deleteProject(@PathVariable String projectId) {
        projectService.delete(projectId);
        return ResponseEntity.noContent().build();
    }
}
