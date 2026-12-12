import { defineConfig } from "@playwright/test";

const runtimeProcess = globalThis as typeof globalThis & {
  process?: {
    env?: Record<string, string | undefined>;
  };
};
const runtimeEnv = runtimeProcess.process?.env ?? {};
const apiBaseUrl = runtimeEnv.VITE_API_BASE_URL?.trim() || "/api/v1";
const apiMockToken = runtimeEnv.VITE_APIFOX_TOKEN?.trim() ?? "";
const apiProxyTarget = runtimeEnv.VITE_API_PROXY_TARGET?.trim() || "http://127.0.0.1:8080";
const enableDemoMode = runtimeEnv.VITE_ENABLE_DEMO_MODE ?? "false";
const e2ePort = runtimeEnv.PLAYWRIGHT_DEV_PORT?.trim() || "4327";
const e2eBaseUrl = `http://127.0.0.1:${e2ePort}`;

export default defineConfig({
  testDir: "./tests/e2e",
  timeout: 180_000,
  fullyParallel: false,
  workers: 1,
  use: {
    baseURL: e2eBaseUrl,
    headless: true,
    trace: "retain-on-failure",
  },
  webServer: {
    command: `./scripts/vp-local.sh dev --host 127.0.0.1 --port ${e2ePort}`,
    url: e2eBaseUrl,
    reuseExistingServer: false,
    timeout: 120_000,
    env: {
      VITE_ENABLE_DEMO_MODE: enableDemoMode,
      VITE_API_BASE_URL: apiBaseUrl,
      ...(apiMockToken ? { VITE_APIFOX_TOKEN: apiMockToken } : {}),
      VITE_API_PROXY_TARGET: apiProxyTarget,
    },
  },
});
