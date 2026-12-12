import { useQuery } from "@tanstack/react-query";

import { queryKeys } from "@/services/api/query-keys";
import {
  getAiDiagnostics,
  getHealthStatus,
  getMediaProcessingDiagnostics,
  getObjectStorageDiagnostics,
  getPptDiagnostics,
  getSystemCapabilities,
} from "@/services/api/system-service";

export function useHealthStatusQuery() {
  return useQuery({
    queryKey: queryKeys.systemHealth,
    queryFn: getHealthStatus,
  });
}

export function useSystemCapabilitiesQuery() {
  return useQuery({
    queryKey: queryKeys.systemCapabilities,
    queryFn: getSystemCapabilities,
  });
}

export function usePptDiagnosticsQuery() {
  return useQuery({
    queryKey: queryKeys.systemDiagnostics("ppt"),
    queryFn: getPptDiagnostics,
  });
}

export function useObjectStorageDiagnosticsQuery() {
  return useQuery({
    queryKey: queryKeys.systemDiagnostics("object-storage"),
    queryFn: getObjectStorageDiagnostics,
  });
}

export function useMediaProcessingDiagnosticsQuery() {
  return useQuery({
    queryKey: queryKeys.systemDiagnostics("media"),
    queryFn: getMediaProcessingDiagnostics,
  });
}

export function useAiDiagnosticsQuery() {
  return useQuery({
    queryKey: queryKeys.systemDiagnostics("ai"),
    queryFn: getAiDiagnostics,
  });
}
