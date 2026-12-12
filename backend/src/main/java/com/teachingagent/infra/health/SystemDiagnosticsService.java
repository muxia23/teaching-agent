package com.teachingagent.infra.health;

import com.teachingagent.ai.provider.AiProviderHealth;
import com.teachingagent.ai.provider.AiProviderRouter;
import com.teachingagent.infra.adapter.FfmpegAdapter;
import com.teachingagent.infra.adapter.FunAsrAdapter;
import com.teachingagent.infra.adapter.ObjectStorageAdapter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class SystemDiagnosticsService {

    private final SystemCapabilitiesService systemCapabilitiesService;
    private final CommandProbeService commandProbeService;
    private final AiProviderRouter aiProviderRouter;
    private final ObjectStorageAdapter objectStorageAdapter;
    private final ObjectProvider<FfmpegAdapter> ffmpegAdapterProvider;
    private final FunAsrAdapter funAsrAdapter;
    private final String objectStorageProvider;
    private final String ossEndpoint;
    private final String ossPublicEndpoint;
    private final String ossBucket;
    private final String ossAccessKeyId;
    private final String ossAccessKeySecret;
    private final String parseEngineProvider;
    private final String aiProvider;
    private final String ffmpegCommand;
    private final String aiBaseUrl;
    private final String aiApiKey;
    private final int aiTimeoutMs;
    private final int aiConnectTimeoutMs;
    private final int aiReadTimeoutMs;
    private final String asrProvider;
    private final String asrApiKey;
    private final String asrBaseHttpUrl;
    private final boolean realtimeEnabled;
    private final String realtimeProvider;
    private final String realtimeApiKey;
    private final String realtimeBaseWebsocketUrl;

    public SystemDiagnosticsService(SystemCapabilitiesService systemCapabilitiesService,
                                    CommandProbeService commandProbeService,
                                    AiProviderRouter aiProviderRouter,
                                    ObjectStorageAdapter objectStorageAdapter,
                                    ObjectProvider<FfmpegAdapter> ffmpegAdapterProvider,
                                    FunAsrAdapter funAsrAdapter,
                                    @Value("${app.providers.object-storage:stub}") String objectStorageProvider,
                                    @Value("${app.oss.endpoint:}") String ossEndpoint,
                                    @Value("${app.oss.public-endpoint:}") String ossPublicEndpoint,
                                    @Value("${app.oss.bucket:}") String ossBucket,
                                    @Value("${app.oss.access-key-id:}") String ossAccessKeyId,
                                    @Value("${app.oss.access-key-secret:}") String ossAccessKeySecret,
                                    @Value("${app.providers.parse-engine:stub}") String parseEngineProvider,
                                    @Value("${app.providers.ai:openai-compatible}") String aiProvider,
                                    @Value("${app.ffmpeg.command:ffmpeg}") String ffmpegCommand,
                                    @Value("${app.ai.base-url:}") String aiBaseUrl,
                                    @Value("${app.ai.api-key:}") String aiApiKey,
                                    @Value("${app.ai.timeout-ms:30000}") int aiTimeoutMs,
                                    @Value("${app.ai.connect-timeout-ms:5000}") int aiConnectTimeoutMs,
                                    @Value("${app.ai.read-timeout-ms:30000}") int aiReadTimeoutMs,
                                    @Value("${app.asr.provider:stub}") String asrProvider,
                                    @Value("${app.asr.api-key:}") String asrApiKey,
                                    @Value("${app.asr.base-http-url:}") String asrBaseHttpUrl,
                                    @Value("${app.asr.realtime.enabled:true}") boolean realtimeEnabled,
                                    @Value("${app.asr.realtime.provider:stub}") String realtimeProvider,
                                    @Value("${app.asr.realtime.api-key:}") String realtimeApiKey,
                                    @Value("${app.asr.realtime.base-websocket-url:}") String realtimeBaseWebsocketUrl) {
        this.systemCapabilitiesService = systemCapabilitiesService;
        this.commandProbeService = commandProbeService;
        this.aiProviderRouter = aiProviderRouter;
        this.objectStorageAdapter = objectStorageAdapter;
        this.ffmpegAdapterProvider = ffmpegAdapterProvider;
        this.funAsrAdapter = funAsrAdapter;
        this.objectStorageProvider = objectStorageProvider;
        this.ossEndpoint = ossEndpoint;
        this.ossPublicEndpoint = ossPublicEndpoint;
        this.ossBucket = ossBucket;
        this.ossAccessKeyId = ossAccessKeyId;
        this.ossAccessKeySecret = ossAccessKeySecret;
        this.parseEngineProvider = parseEngineProvider;
        this.aiProvider = aiProvider;
        this.ffmpegCommand = ffmpegCommand;
        this.aiBaseUrl = aiBaseUrl;
        this.aiApiKey = aiApiKey;
        this.aiTimeoutMs = aiTimeoutMs;
        this.aiConnectTimeoutMs = aiConnectTimeoutMs;
        this.aiReadTimeoutMs = aiReadTimeoutMs;
        this.asrProvider = asrProvider;
        this.asrApiKey = asrApiKey;
        this.asrBaseHttpUrl = asrBaseHttpUrl;
        this.realtimeEnabled = realtimeEnabled;
        this.realtimeProvider = realtimeProvider;
        this.realtimeApiKey = realtimeApiKey;
        this.realtimeBaseWebsocketUrl = realtimeBaseWebsocketUrl;
    }

    public PptEnvironmentVO ppt() {
        return systemCapabilitiesService.capabilities().ppt();
    }

    public ObjectStorageDiagnosticsVO objectStorage() {
        boolean runningInStubMode = !"oss".equalsIgnoreCase(objectStorageProvider);
        boolean configured = runningInStubMode || hasText(ossEndpoint) && hasText(ossBucket)
                && hasText(ossAccessKeyId) && hasText(ossAccessKeySecret);
        boolean healthy = runningInStubMode || (configured && objectStorageAdapter.isHealthy());
        boolean officePreviewReady = !runningInStubMode && healthy && usesPublicOfficePreviewEndpoint();
        String status;
        String recommendation;
        if (runningInStubMode) {
            status = "STUB";
            recommendation = "当前对象存储仍是 stub/local 演示模式；若要让 PPT/DOCX 走 Office 在线预览，请切换 OBJECT_STORAGE_PROVIDER=oss 并补齐 OSS 配置。";
        } else if (!configured) {
            status = "MISSING_CONFIGURATION";
            recommendation = "OSS provider 已启用，但 endpoint / bucket / access key 配置不完整。";
        } else if (!healthy) {
            status = "DEGRADED";
            recommendation = "OSS 配置存在，但健康探测失败。请检查 bucket、endpoint、AK/SK 与网络连通性。";
        } else if (!officePreviewReady) {
            status = "READY";
            recommendation = "OSS provider 已就绪，但当前 access-link endpoint 仍可能不是 Office 可访问的公网地址。若要启用 PPT/DOCX 内嵌预览，请改用公网 OSS endpoint，或配置 OSS_PUBLIC_ENDPOINT。";
        } else {
            status = "READY";
            recommendation = "OSS provider 已就绪，可用于 material/source/artifact/interactive file 的统一存储、access-link 生成，以及 PPT/DOCX 的 Office 在线预览。";
        }
        return new ObjectStorageDiagnosticsVO(
                status,
                runningInStubMode,
                configured,
                healthy,
                objectStorageAdapter.provider(),
                maskBlank(ossEndpoint),
                maskBlank(ossPublicEndpoint),
                maskBlank(ossBucket),
                true,
                officePreviewReady,
                recommendation
        );
    }

    public MediaProcessingDiagnosticsVO media() {
        FfmpegAdapter ffmpegAdapter = ffmpegAdapterProvider.getIfAvailable();
        String ffmpegProvider = ffmpegAdapter == null ? "unavailable" : ffmpegAdapter.provider();
        CommandCapabilityVO ffmpeg = commandProbeService.detectCommand(ffmpegCommand);
        boolean realFfmpegConfigured = ffmpegProvider != null && !ffmpegProvider.toLowerCase(Locale.ROOT).contains("stub");
        boolean realBatchAsrConfigured = !"stub".equalsIgnoreCase(asrProvider);
        boolean publicObjectStorageRequired = realBatchAsrConfigured;
        boolean batchAsrReady = !realBatchAsrConfigured
                || hasText(asrApiKey) && !isStubStorageProvider();
        boolean realRealtimeConfigured = realtimeEnabled && !"stub".equalsIgnoreCase(realtimeProvider);
        boolean realtimeAsrReady = !realRealtimeConfigured || hasText(realtimeApiKey);

        List<String> missing = new ArrayList<>();
        if (realFfmpegConfigured && !ffmpeg.available()) {
            missing.add("ffmpeg");
        }
        if (realBatchAsrConfigured && !hasText(asrApiKey)) {
            missing.add("asr-api-key");
        }
        if (realBatchAsrConfigured && isStubStorageProvider()) {
            missing.add("public-object-storage");
        }
        if (realRealtimeConfigured && !hasText(realtimeApiKey)) {
            missing.add("realtime-asr-api-key");
        }

        String status;
        String recommendation;
        if (!realFfmpegConfigured && !realBatchAsrConfigured && !realRealtimeConfigured) {
            status = "STUB";
            recommendation = "当前音视频链路仍在 stub/demo 模式；若要真实部署，请启用 router/hybrid + FFmpeg，并配置 Fun-ASR / DashScope 凭证。";
        } else if (missing.isEmpty()) {
            status = "READY";
            recommendation = "FFmpeg 与 ASR 的最小真实部署前提已满足，可继续做音频转写和视频抽音频验收。";
        } else {
            status = "MISSING_DEPENDENCIES";
            recommendation = "音视频真实链路尚未就绪，缺少 " + String.join(", ", missing) + "。";
        }

        return new MediaProcessingDiagnosticsVO(
                status,
                parseEngineProvider,
                ffmpegProvider,
                realFfmpegConfigured,
                ffmpegCommand,
                ffmpeg,
                funAsrAdapter.provider(),
                hasText(asrApiKey),
                maskBlank(asrBaseHttpUrl),
                publicObjectStorageRequired,
                batchAsrReady,
                realtimeEnabled,
                realtimeProvider,
                hasText(realtimeApiKey),
                maskBlank(realtimeBaseWebsocketUrl),
                realtimeAsrReady,
                List.copyOf(missing),
                recommendation
        );
    }

    public AiDiagnosticsVO ai() {
        boolean mockMode = "mock".equalsIgnoreCase(aiProviderRouter.provider());
        List<String> missing = new ArrayList<>();
        if (!mockMode) {
            if (!hasText(aiBaseUrl)) {
                missing.add("ai-base-url");
            }
            if (!hasText(aiApiKey)) {
                missing.add("ai-api-key");
            }
        }

        String status;
        String recommendation;
        boolean configured;
        boolean ready;
        String healthEndpoint = null;
        Integer healthHttpStatus = null;
        String detail = null;
        if (mockMode) {
            status = "MOCK";
            configured = true;
            ready = true;
            recommendation = "当前 AI provider 走 mock，可用于与 AI 同学联调协议、样例和后端主链路打桩验证。";
        } else if (!missing.isEmpty()) {
            status = "MISSING_CONFIGURATION";
            configured = false;
            ready = false;
            recommendation = "AI remote provider 已启用，但缺少 " + String.join(", ", missing)
                    + "。当前不会假装成功，建议先补齐 baseUrl / apiKey。";
        } else {
            AiProviderHealth health = aiProviderRouter.health();
            status = health.status();
            configured = true;
            ready = health.ready();
            healthEndpoint = health.endpoint();
            healthHttpStatus = health.httpStatus();
            detail = health.detail();
            recommendation = switch (status) {
                case "READY" -> "AI remote provider 已连通，远程联调已具备最小健康前提。";
                case "CONFIGURED" -> "AI remote provider 配置已齐全，但远端未实现 /health 探针；可继续做请求级联调。";
                case "TIMEOUT" -> "AI remote provider 已配置，但健康探针超时。请检查超时设置、网络和远端处理时长。";
                case "UNREACHABLE" -> "AI remote provider 已配置，但当前不可达。请检查 baseUrl、网络连通性和服务状态。";
                case "INVALID_RESPONSE" -> "AI remote provider 已配置，但健康探针返回了非法响应。请按契约返回 JSON。";
                default -> "AI remote provider 已配置，当前状态为 " + status + "。";
            };
        }
        return new AiDiagnosticsVO(
                status,
                mockMode,
                configured,
                aiProviderRouter.provider(),
                maskBlank(aiBaseUrl),
                hasText(aiApiKey),
                aiTimeoutMs,
                aiConnectTimeoutMs,
                aiReadTimeoutMs,
                healthEndpoint,
                healthHttpStatus,
                ready,
                List.copyOf(missing),
                detail,
                recommendation
        );
    }

    private boolean isStubStorageProvider() {
        String provider = objectStorageAdapter.provider();
        return provider == null
                || "stub".equalsIgnoreCase(provider)
                || "mock".equalsIgnoreCase(provider);
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private boolean usesPublicOfficePreviewEndpoint() {
        String accessEndpoint = hasText(ossPublicEndpoint) ? ossPublicEndpoint : ossEndpoint;
        if (!hasText(accessEndpoint)) {
            return false;
        }
        String normalized = accessEndpoint.trim().toLowerCase(Locale.ROOT);
        return !normalized.contains("-internal")
                && !normalized.contains(".internal")
                && !normalized.contains("127.0.0.1")
                && !normalized.contains("localhost");
    }

    private String maskBlank(String value) {
        return hasText(value) ? value : null;
    }
}
