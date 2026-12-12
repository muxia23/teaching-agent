package com.teachingagent.material.controller;

import com.teachingagent.common.api.ApiResponse;
import com.teachingagent.common.pagination.PageResult;
import com.teachingagent.common.trace.TraceIdContext;
import com.teachingagent.material.dto.*;
import com.teachingagent.material.service.MaterialService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@Validated
public class MaterialController {

    private final MaterialService materialService;

    public MaterialController(MaterialService materialService) {
        this.materialService = materialService;
    }
    //分页查询项目资料
    @GetMapping("/projects/{projectId}/materials")
    public ApiResponse<PageResult<MaterialVO>> listProjectMaterials(@PathVariable String projectId,
                                                                    @RequestParam(defaultValue = "1") @Min(1) int page,
                                                                    @RequestParam(defaultValue = "10") @Min(1) @Max(100) int pageSize,
                                                                    @RequestParam(defaultValue = "DESC") String sortDirection,
                                                                    @RequestParam(required = false) String keyword,
                                                                    @RequestParam(required = false) String fileType,
                                                                    @RequestParam(required = false) String parseStatus) {
        return ApiResponse.success(TraceIdContext.get(),
                materialService.listByProject(projectId, page, pageSize, sortDirection, keyword, fileType, parseStatus));
    }
    //上传资料
    @PostMapping(value = "/projects/{projectId}/materials", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<MaterialVO>> createProjectMaterial(@PathVariable String projectId,
                                                                         @ModelAttribute MaterialCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(TraceIdContext.get(), materialService.create(projectId, request)));
    }
    //查询资料详情
    @GetMapping("/materials/{materialId}")
    public ApiResponse<MaterialVO> getMaterial(@PathVariable String materialId) {
        return ApiResponse.success(TraceIdContext.get(), materialService.get(materialId));
    }
    //更新资料元信息
    @PatchMapping("/materials/{materialId}")
    public ApiResponse<MaterialVO> updateMaterial(@PathVariable String materialId, @RequestBody MaterialUpdateRequest request) {
        return ApiResponse.success(TraceIdContext.get(), materialService.update(materialId, request));
    }
    //删除资料
    @DeleteMapping("/materials/{materialId}")
    public ResponseEntity<Void> deleteMaterial(@PathVariable String materialId) {
        materialService.delete(materialId);
        return ResponseEntity.noContent().build();
    }
    //获取资料访问链接
    @GetMapping("/materials/{materialId}/access-link")
    public ApiResponse<AccessLinkVO> getMaterialAccessLink(@PathVariable String materialId) {
        return ApiResponse.success(TraceIdContext.get(), materialService.getAccessLink(materialId));
    }
}
