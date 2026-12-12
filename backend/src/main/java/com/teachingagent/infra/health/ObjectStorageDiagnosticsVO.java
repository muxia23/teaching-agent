package com.teachingagent.infra.health;

public record ObjectStorageDiagnosticsVO(
        String status,
        boolean runningInStubMode,
        boolean configured,
        boolean healthy,
        String provider,
        String endpoint,
        String publicEndpoint,
        String bucket,
        boolean accessLinkSupported,
        boolean officePreviewReady,
        String recommendation
) {
}
