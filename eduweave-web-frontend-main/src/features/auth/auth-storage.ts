import type { SessionTokenData, UserProfile, UserSummary } from "@/services/api/types";

const AUTH_STORAGE_KEY = "eduweave.auth.session";

export type StoredSession = {
  tokenType: string;
  accessToken: string;
  refreshToken: string;
  user: UserSummary;
};

function isBrowser() {
  return typeof window !== "undefined";
}

export function getStoredSession(): StoredSession | null {
  if (!isBrowser()) {
    return null;
  }

  const rawValue = window.localStorage.getItem(AUTH_STORAGE_KEY);

  if (!rawValue) {
    return null;
  }

  try {
    return JSON.parse(rawValue) as StoredSession;
  } catch {
    window.localStorage.removeItem(AUTH_STORAGE_KEY);
    return null;
  }
}

export function setStoredSession(session: SessionTokenData | StoredSession) {
  if (!isBrowser()) {
    return;
  }

  const value: StoredSession = {
    tokenType: session.tokenType,
    accessToken: session.accessToken,
    refreshToken: session.refreshToken,
    user: session.user,
  };

  window.localStorage.setItem(AUTH_STORAGE_KEY, JSON.stringify(value));
}

export function clearStoredSession() {
  if (!isBrowser()) {
    return;
  }

  window.localStorage.removeItem(AUTH_STORAGE_KEY);
}

export function getAccessToken() {
  return getStoredSession()?.accessToken ?? null;
}

export function getRefreshToken() {
  return getStoredSession()?.refreshToken ?? null;
}

export function toUserProfile(user: UserSummary): UserProfile {
  return {
    id: user.id,
    username: user.name,
    name: user.name,
    role: "TEACHER",
    createdAt: new Date().toISOString(),
  };
}
