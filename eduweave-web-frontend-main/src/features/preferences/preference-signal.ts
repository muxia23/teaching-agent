import { useQueryClient } from "@tanstack/react-query";
import { useCallback, useSyncExternalStore } from "react";

import { isApifoxMock, isDemoMode } from "@/lib/env";
import {
  preferenceQueryKeys,
  sendPreferenceSignal,
  type PreferenceCandidate,
} from "@/services/api/preferences-service";

// The one suggestion shown in the corner. Closing it only hides it; it stays under "My preferences".
let shown: PreferenceCandidate | null = null;
const listeners = new Set<() => void>();

function setShown(next: PreferenceCandidate | null) {
  shown = next;
  listeners.forEach((listener) => listener());
}

export function hidePreferenceSuggestion() {
  setShown(null);
}

export function useShownPreferenceSuggestion() {
  return useSyncExternalStore(
    (listener) => {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
    () => shown,
  );
}

/**
 * Reports what the teacher just wrote (an Ask AI instruction or generation requirements). It runs in the
 * background and never shows an error: memory must not get in the way of preparing slides.
 */
export function usePreferenceSignal() {
  const queryClient = useQueryClient();
  return useCallback(
    (projectId: string, text: string, source: "revision" | "generation") => {
      if (isDemoMode || isApifoxMock || text.trim().length < 4) {
        return;
      }
      void sendPreferenceSignal({ projectId, text: text.trim(), source })
        .then((candidate) => {
          if (candidate) {
            setShown(candidate);
            void queryClient.invalidateQueries({ queryKey: preferenceQueryKeys.overview });
          }
        })
        .catch(() => undefined);
    },
    [queryClient],
  );
}
