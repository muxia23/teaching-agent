package com.teachingagent.infra.health;

import com.teachingagent.common.api.ApiResponse;
import com.teachingagent.common.trace.TraceIdContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SystemCapabilitiesController {

    private final SystemCapabilitiesService systemCapabilitiesService;

    public SystemCapabilitiesController(SystemCapabilitiesService systemCapabilitiesService) {
        this.systemCapabilitiesService = systemCapabilitiesService;
    }

    @GetMapping("/system/capabilities")
    public ApiResponse<SystemCapabilitiesVO> getCapabilities() {
        return ApiResponse.success(TraceIdContext.get(), systemCapabilitiesService.capabilities());
    }
}
