import type { ApiErrorPayload } from "@/services/api/types";

export class ApiError extends Error {
  public readonly status: number;
  public readonly payload?: ApiErrorPayload;

  public constructor(message: string, status: number, payload?: ApiErrorPayload) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.payload = payload;
  }
}

export function getErrorMessage(error: unknown, fallback = "Request failed. Please try again.") {
  if (error instanceof ApiError) {
    return error.payload?.suggestion ?? error.message;
  }

  if (error instanceof Error) {
    return error.message;
  }

  return fallback;
}
