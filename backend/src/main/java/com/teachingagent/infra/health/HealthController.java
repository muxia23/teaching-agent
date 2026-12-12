package com.teachingagent.infra.health;

import com.teachingagent.common.api.ApiResponse;
import com.teachingagent.common.trace.TraceIdContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {

    private final HealthService healthService;

    public HealthController(HealthService healthService) {
        this.healthService = healthService;
    }
    //系统健康检查
    @GetMapping("/health")
    public ApiResponse<HealthStatusVO> getHealthStatus() {
        return ApiResponse.success(TraceIdContext.get(), healthService.status());
    }
}
