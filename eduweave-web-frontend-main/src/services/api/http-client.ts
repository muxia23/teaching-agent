import {
  clearStoredSession,
  getAccessToken,
  getRefreshToken,
  setStoredSession,
} from "@/features/auth/auth-storage";
import { apiBaseUrl, apiMockToken, isApifoxMock } from "@/lib/env";
import { ApiError } from "@/services/api/api-error";
import type {
  ApiErrorPayload,
  ApifoxErrorPayload,
  SessionTokenData,
  SuccessEnvelope,
} from "@/services/api/types";

export type HttpMethod = "GET" | "POST" | "PUT" | "PATCH" | "DELETE";

export type RequestOptions = {
  method?: HttpMethod;
  headers?: HeadersInit;
  body?: BodyInit | null;
  signal?: AbortSignal;
  skipAuthRefresh?: boolean;
};

let refreshSessionPromise: Promise<string | null> | null = null;

function buildRequestUrl(path: string) {
  if (/^https?:\/\//.test(path)) {
    return new URL(path);
  }

  const normalizedPath = path.startsWith("/") ? path : `/${path}`;
  const browserOrigin = typeof window !== "undefined" ? window.location.origin : "http://localhost";

  if (!apiBaseUrl) {
    return new URL(normalizedPath, browserOrigin);
  }

  if (apiBaseUrl.startsWith("/")) {
    return new URL(`${apiBaseUrl.replace(/\/+$/, "")}${normalizedPath}`, browserOrigin);
  }

  const normalizedBaseUrl = apiBaseUrl.replace(/\/+$/, "");
  return new URL(`${normalizedBaseUrl}${normalizedPath}`);
}

async function refreshAccessToken() {
  if (refreshSessionPromise) {
    return refreshSessionPromise;
  }

  const refreshToken = getRefreshToken();

  if (!refreshToken) {
    return null;
  }

  refreshSessionPromise = (async () => {
    const requestUrl = buildRequestUrl("/sessions/refresh");
    const headers = new Headers({
      Accept: "application/json",
      "Content-Type": "application/json",
    });

    if (isApifoxMock && apiMockToken && !headers.has("apifoxToken")) {
      headers.set("apifoxToken", apiMockToken);
    }

    if (isApifoxMock && apiMockToken && !requestUrl.searchParams.has("apifoxToken")) {
      requestUrl.searchParams.set("apifoxToken", apiMockToken);
    }

    const response = await fetch(requestUrl.toString(), {
      method: "POST",
      headers,
      body: JSON.stringify({ refreshToken }),
    });

    if (!response.ok) {
      clearStoredSession();
      return null;
    }

    const payload = (await response.json()) as SuccessEnvelope<SessionTokenData>;
    setStoredSession(payload.data);
    return payload.data.accessToken;
  })();

  try {
    return await refreshSessionPromise;
  } finally {
    refreshSessionPromise = null;
  }
}

function buildRequestHeaders(options: RequestOptions, accessTokenOverride?: string | null) {
  const accessToken = accessTokenOverride ?? getAccessToken();
  const headers = new Headers(options.headers);

  if (!headers.has("Accept")) {
    headers.set("Accept", "application/json");
  }

  if (accessToken && !headers.has("Authorization")) {
    headers.set("Authorization", `Bearer ${accessToken}`);
  }

  if (isApifoxMock && apiMockToken && !headers.has("apifoxToken")) {
    headers.set("apifoxToken", apiMockToken);
  }

  return headers;
}

function buildRequestOptions(path: string, options: RequestOptions, accessTokenOverride?: string | null) {
  const headers = buildRequestHeaders(options, accessTokenOverride);
  const requestUrl = buildRequestUrl(path);

  if (isApifoxMock && apiMockToken && !requestUrl.searchParams.has("apifoxToken")) {
    requestUrl.searchParams.set("apifoxToken", apiMockToken);
  }

  return {
    headers,
    requestUrl,
  };
}

async function performFetch(
  path: string,
  options: RequestOptions,
  accessTokenOverride?: string | null,
) {
  const { headers, requestUrl } = buildRequestOptions(path, options, accessTokenOverride);
  return fetch(requestUrl.toString(), {
    method: options.method ?? "GET",
    headers,
    body: options.body,
    signal: options.signal,
  });
}

async function buildApiErrorResponse(path: string, response: Response) {
  const contentType = response.headers.get("content-type") ?? "";
  const canParseJson = contentType.includes("application/json");
  const payload = canParseJson
    ? ((await response.json()) as ApiErrorPayload | ApifoxErrorPayload)
    : null;

  const apifoxError = (payload as ApifoxErrorPayload | null)?.apifoxError;

  if (apifoxError?.message) {
    return new ApiError(apifoxError.message, apifoxError.code ?? response.status, {
      code: apifoxError.code ?? response.status,
      message: apifoxError.message,
      traceId: response.headers.get("x-fc-request-id") ?? "",
      status: apifoxError.code ?? response.status,
      errorType: "APIFOX_MOCK",
      path,
      timestamp: new Date().toISOString(),
      suggestion:
        "Set VITE_APIFOX_TOKEN, or add apifoxToken to the current mock URL.",
    });
  }

  const errorPayload = (payload ?? undefined) as ApiErrorPayload | undefined;
  return new ApiError(
    errorPayload?.message ?? `Request failed with status ${response.status}`,
    response.status,
    errorPayload,
  );
}

export async function httpFetch(path: string, options: RequestOptions = {}) {
  let response = await performFetch(path, options);

  if (
    response.status === 401 &&
    !options.skipAuthRefresh &&
    !path.startsWith("/sessions") &&
    !path.startsWith("/users/me")
  ) {
    const refreshedAccessToken = await refreshAccessToken();

    if (refreshedAccessToken) {
      response = await performFetch(path, options, refreshedAccessToken);
    }
  }

  if (!response.ok) {
    throw await buildApiErrorResponse(path, response);
  }

  return response;
}

export async function httpRequest<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const response = await httpFetch(path, options);

  if (response.status === 204) {
    return undefined as T;
  }

  const contentType = response.headers.get("content-type") ?? "";
  const canParseJson = contentType.includes("application/json");
  const payload = canParseJson ? ((await response.json()) as T) : null;

  return payload as T;
}

export function toJsonBody<T>(input: T) {
  return {
    body: JSON.stringify(input),
    headers: {
      "Content-Type": "application/json",
    },
  };
}
