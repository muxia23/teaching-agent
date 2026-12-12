package com.teachingagent.infra.health;

import java.util.List;

public record MediaProcessingDiagnosticsVO(
        String status,
        String parseEngineProvider,
        String ffmpegProvider,
        boolean realFfmpegConfigured,
        String ffmpegCommand,
        CommandCapabilityVO ffmpeg,
        String asrProvider,
        boolean asrApiKeyConfigured,
        String asrBaseHttpUrl,
        boolean publicObjectStorageRequired,
        boolean batchAsrReady,
        boolean realtimeEnabled,
        String realtimeProvider,
        boolean realtimeApiKeyConfigured,
        String realtimeBaseWebsocketUrl,
        boolean realtimeAsrReady,
        List<String> missingDependencies,
        String recommendation
) {
}
