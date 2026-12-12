package com.teachingagent.infra.health;

import java.util.List;

public record AiDiagnosticsVO(
        String status,
        boolean runningInMockMode,
        boolean configured,
        String provider,
        String baseUrl,
        boolean apiKeyConfigured,
        int timeoutMs,
        int connectTimeoutMs,
        int readTimeoutMs,
        String healthEndpoint,
        Integer healthHttpStatus,
        boolean ready,
        List<String> missing,
        String detail,
        String recommendation
) {
}
