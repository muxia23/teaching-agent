import { defineConfig } from "vite-plus";
import tailwindcss from "@tailwindcss/vite";

const runtimeProcess = globalThis as typeof globalThis & {
  process?: {
    env?: Record<string, string | undefined>;
  };
};
const apiProxyTarget =
  runtimeProcess.process?.env?.VITE_API_PROXY_TARGET?.trim() || "http://127.0.0.1:8080";
type ProxyRequestLike = {
  removeHeader(name: string): void;
};
type ProxyServerLike = {
  on(event: "proxyReq", listener: (proxyRequest: ProxyRequestLike) => void): void;
};

export default defineConfig({
  test: {
    env: {
      VITE_ENABLE_DEMO_MODE: "true",
    },
    exclude: ["**/node_modules/**", "**/dist/**", "tests/e2e/**"],
  },
  staged: {
    "*": "vp check --fix",
  },
  lint: { options: { typeAware: true, typeCheck: true } },
  server: apiProxyTarget
    ? {
        allowedHosts: ["dev.exit0.link", ".exit0.link", "localhost", "127.0.0.1"],
        proxy: {
          "/api": {
            target: apiProxyTarget,
            changeOrigin: true,
            secure: false,
            configure: (proxy) => {
              (proxy as unknown as ProxyServerLike).on("proxyReq", (proxyRequest) => {
                proxyRequest.removeHeader("origin");
                proxyRequest.removeHeader("referer");
              });
            },
          },
        },
      }
    : {
        allowedHosts: ["dev.exit0.link", ".exit0.link", "localhost", "127.0.0.1"],
      },
  resolve: {
    alias: {
      "@": new URL("./src", import.meta.url).pathname,
    },
  },
  plugins: [tailwindcss()],
});
