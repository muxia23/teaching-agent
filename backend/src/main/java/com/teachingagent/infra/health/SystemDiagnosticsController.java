package com.teachingagent.infra.health;

import com.teachingagent.common.api.ApiResponse;
import com.teachingagent.common.trace.TraceIdContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SystemDiagnosticsController {

    private final SystemDiagnosticsService systemDiagnosticsService;

    public SystemDiagnosticsController(SystemDiagnosticsService systemDiagnosticsService) {
        this.systemDiagnosticsService = systemDiagnosticsService;
    }

    @GetMapping("/system/diagnostics/ppt")
    public ApiResponse<PptEnvironmentVO> getPptDiagnostics() {
        return ApiResponse.success(TraceIdContext.get(), systemDiagnosticsService.ppt());
    }

    @GetMapping("/system/diagnostics/object-storage")
    public ApiResponse<ObjectStorageDiagnosticsVO> getObjectStorageDiagnostics() {
        return ApiResponse.success(TraceIdContext.get(), systemDiagnosticsService.objectStorage());
    }

    @GetMapping("/system/diagnostics/media")
    public ApiResponse<MediaProcessingDiagnosticsVO> getMediaDiagnostics() {
        return ApiResponse.success(TraceIdContext.get(), systemDiagnosticsService.media());
    }

    @GetMapping("/system/diagnostics/ai")
    public ApiResponse<AiDiagnosticsVO> getAiDiagnostics() {
        return ApiResponse.success(TraceIdContext.get(), systemDiagnosticsService.ai());
    }
}
