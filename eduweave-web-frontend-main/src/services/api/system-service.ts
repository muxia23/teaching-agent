import { isDemoMode } from "@/lib/env";
import { httpRequest } from "@/services/api/http-client";
import type {
  AiDiagnostics,
  HealthStatus,
  MediaProcessingDiagnostics,
  ObjectStorageDiagnostics,
  SuccessEnvelope,
  SystemCapabilities,
} from "@/services/api/types";

export async function getHealthStatus() {
  if (isDemoMode) {
    return {
      service: "eduweave-demo",
      status: "UP",
      checkedAt: new Date().toISOString(),
      dependencies: {
        database: "UP",
        redis: "UP",
        objectStorage: "UP",
        searchEngine: "UP",
      },
    } satisfies HealthStatus;
  }

  const response = await httpRequest<SuccessEnvelope<HealthStatus>>("/health");
  return response.data;
}

export async function getSystemCapabilities() {
  if (isDemoMode) {
    return {
      activeProfiles: ["demo"],
      demoMode: true,
      providers: {
        objectStorage: "demo",
        search: "demo",
        parseEngine: "demo",
        generationEngine: "demo",
      },
      ppt: {
        status: "DEMO",
        runningInStubMode: true,
        realRendererConfigured: false,
        realPptxReady: false,
        missingDependencies: [],
      },
    } satisfies SystemCapabilities;
  }

  const response = await httpRequest<SuccessEnvelope<SystemCapabilities>>("/system/capabilities");
  return response.data;
}

export async function getPptDiagnostics() {
  if (isDemoMode) {
    return (await getSystemCapabilities()).ppt;
  }

  const response = await httpRequest<SuccessEnvelope<SystemCapabilities["ppt"]>>(
    "/system/diagnostics/ppt",
  );
  return response.data;
}

export async function getObjectStorageDiagnostics() {
  if (isDemoMode) {
    return {
      status: "DEMO",
      runningInStubMode: true,
      configured: true,
      healthy: true,
      provider: "demo",
      accessLinkSupported: true,
      officePreviewReady: false,
    } satisfies ObjectStorageDiagnostics;
  }

  const response = await httpRequest<SuccessEnvelope<ObjectStorageDiagnostics>>(
    "/system/diagnostics/object-storage",
  );
  return response.data;
}

export async function getMediaProcessingDiagnostics() {
  if (isDemoMode) {
    return {
      status: "DEMO",
      parseEngineProvider: "demo",
      ffmpegProvider: "demo",
      realFfmpegConfigured: false,
      asrApiKeyConfigured: false,
      publicObjectStorageRequired: false,
      batchAsrReady: true,
      realtimeEnabled: true,
      realtimeApiKeyConfigured: false,
      realtimeAsrReady: true,
      missingDependencies: [],
    } satisfies MediaProcessingDiagnostics;
  }

  const response = await httpRequest<SuccessEnvelope<MediaProcessingDiagnostics>>(
    "/system/diagnostics/media",
  );
  return response.data;
}

export async function getAiDiagnostics() {
  if (isDemoMode) {
    return {
      status: "DEMO",
      runningInMockMode: true,
      configured: true,
      provider: "demo",
      apiKeyConfigured: false,
      timeoutMs: 0,
      connectTimeoutMs: 0,
      readTimeoutMs: 0,
      ready: true,
      missing: [],
    } satisfies AiDiagnostics;
  }

  const response = await httpRequest<SuccessEnvelope<AiDiagnostics>>("/system/diagnostics/ai");
  return response.data;
}
