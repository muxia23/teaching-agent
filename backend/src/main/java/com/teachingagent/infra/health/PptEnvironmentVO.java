package com.teachingagent.infra.health;

import java.util.List;

public record PptEnvironmentVO(
        String status,
        boolean runningInStubMode,
        boolean realRendererConfigured,
        boolean realPptxReady,
        String coursewareRendererProvider,
        String pptmasterBaseUrl,
        String pptmasterVersion,
        List<String> missingDependencies,
        String recommendation
) {
}
