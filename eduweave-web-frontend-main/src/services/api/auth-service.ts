import { isDemoMode } from "@/lib/env";
import { httpRequest, toJsonBody } from "@/services/api/http-client";
import type {
  EmailVerificationCodeSendInput,
  EmailVerificationCodeSendResult,
  SessionTokenData,
  SuccessEnvelope,
  UserProfile,
  UserRegisterInput,
} from "@/services/api/types";
import { demoGetCurrentUser, demoLogin, demoLogout } from "@/services/demo/demo-data";

export async function createSession(input: { username: string; password: string }) {
  if (isDemoMode) {
    return demoLogin(input.username, input.password);
  }

  const response = await httpRequest<SuccessEnvelope<SessionTokenData>>("/sessions", {
    method: "POST",
    ...toJsonBody(input),
  });

  return response.data;
}

export async function refreshSession(input: { refreshToken: string }) {
  if (isDemoMode) {
    return demoLogin("teacher01", "123456");
  }

  const response = await httpRequest<SuccessEnvelope<SessionTokenData>>("/sessions/refresh", {
    method: "POST",
    ...toJsonBody(input),
  });

  return response.data;
}

export async function createSessionToken(input: { refreshToken: string }) {
  if (isDemoMode) {
    return demoLogin("teacher01", "123456");
  }

  const response = await httpRequest<SuccessEnvelope<SessionTokenData>>("/session-tokens", {
    method: "POST",
    ...toJsonBody(input),
  });

  return response.data;
}

export async function sendRegisterEmailVerificationCode(
  input: EmailVerificationCodeSendInput,
) {
  if (isDemoMode) {
    return {
      email: input.email,
      scene: "REGISTER",
      provider: "demo",
      expiresIn: 300,
      resendCooldownSeconds: 60,
    } satisfies EmailVerificationCodeSendResult;
  }

  const response = await httpRequest<SuccessEnvelope<EmailVerificationCodeSendResult>>(
    "/users/register/email-verification-codes",
    {
      method: "POST",
      ...toJsonBody(input),
    },
  );

  return response.data;
}

export async function registerUser(input: UserRegisterInput) {
  if (isDemoMode) {
    return demoLogin(input.email, input.password);
  }

  const response = await httpRequest<SuccessEnvelope<SessionTokenData>>("/users/register", {
    method: "POST",
    ...toJsonBody(input),
  });

  return response.data;
}

export async function getCurrentUser() {
  if (isDemoMode) {
    return demoGetCurrentUser();
  }

  const response = await httpRequest<SuccessEnvelope<UserProfile>>("/users/me");
  return response.data;
}

export async function deleteCurrentSession() {
  if (isDemoMode) {
    return demoLogout();
  }

  await httpRequest<void>("/sessions/current", {
    method: "DELETE",
  });
}
