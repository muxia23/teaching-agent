import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { PropsWithChildren } from "react";
import { createContext, useContext, useMemo, useState } from "react";

import {
  clearStoredSession,
  getStoredSession,
  setStoredSession,
} from "@/features/auth/auth-storage";
import { deleteCurrentSession, getCurrentUser } from "@/services/api/auth-service";
import type { SessionTokenData, UserProfile } from "@/services/api/types";

type AuthContextValue = {
  user: UserProfile | null;
  isAuthenticated: boolean;
  isPending: boolean;
  login: (session: SessionTokenData) => void;
  logout: () => Promise<void>;
};

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: PropsWithChildren) {
  const queryClient = useQueryClient();
  const [session, setSession] = useState(getStoredSession());
  const userQuery = useQuery({
    queryKey: ["auth", "current-user", session?.user.id ?? "guest"],
    queryFn: getCurrentUser,
    retry: false,
    staleTime: 60_000,
    enabled: Boolean(session),
  });
  const logoutMutation = useMutation({
    mutationFn: deleteCurrentSession,
    onSettled: async () => {
      clearStoredSession();
      setSession(null);
      await queryClient.invalidateQueries();
    },
  });

  const value = useMemo<AuthContextValue>(
    () => ({
      user: userQuery.data ?? null,
      isAuthenticated: Boolean(session),
      isPending: userQuery.isLoading || logoutMutation.isPending,
      login: (session) => {
        setStoredSession(session);
        setSession(getStoredSession());
        void queryClient.invalidateQueries({ queryKey: ["auth"] });
      },
      logout: async () => {
        await logoutMutation.mutateAsync();
      },
    }),
    [logoutMutation, queryClient, session, userQuery.data, userQuery.isLoading],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const context = useContext(AuthContext);

  if (!context) {
    throw new Error("useAuth must be used within AuthProvider");
  }

  return context;
}
