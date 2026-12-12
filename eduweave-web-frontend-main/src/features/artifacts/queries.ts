import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useMemo } from "react";

import {
  changeDeckDraft,
  getDeckCandidates,
  discardDeckDraft,
  getArtifact,
  getArtifactAccessLink,
  getArtifactContent,
  getDeckDraft,
  getDeckSettings,
  getPrimaryArtifact,
  getPrimaryArtifactAccessLink,
  getSlideDeck,
  listProjectArtifacts,
  listVersionPreferences,
  redoDeckDraft,
  reviseSlideDeck,
  saveDeckDraft,
  saveDeckSettings,
  saveRevision,
  setVersionPreference,
  undoDeckDraft,
} from "@/services/api/artifacts-service";
import { queryKeys } from "@/services/api/query-keys";
import type { DeckRevisionInput } from "@/services/api/artifacts-service";
import type { ArtifactListParams, VersionPreferenceFamily } from "@/services/api/types";

const DEFAULT_ARTIFACT_PARAMS: ArtifactListParams = { pageSize: 100 };
const HISTORY_PAGE_SIZE = 60;

export function useProjectArtifactsQuery(
  projectId: string | undefined,
  params: ArtifactListParams = DEFAULT_ARTIFACT_PARAMS,
) {
  const filterKey = JSON.stringify(params);

  return useQuery({
    queryKey: projectId ? [...queryKeys.artifacts(projectId), filterKey] : ["artifacts", "missing"],
    queryFn: () => listProjectArtifacts(projectId ?? "", params),
    enabled: Boolean(projectId),
    refetchInterval: 5_000,
  });
}

/**
 * The lesson's files, newest first, loaded a page at a time so the oldest versions stay reachable.
 * `items` holds every page loaded so far; `loadOlder` fetches the next one.
 */
export function useProjectArtifactHistoryQuery(projectId: string | undefined) {
  const query = useInfiniteQuery({
    queryKey: projectId ? [...queryKeys.artifacts(projectId), "history"] : ["artifacts", "missing", "history"],
    queryFn: ({ pageParam }) => listProjectArtifacts(projectId ?? "", { page: pageParam, pageSize: HISTORY_PAGE_SIZE }),
    initialPageParam: 1,
    getNextPageParam: (last) => (last.pageInfo?.hasNext ? last.pageInfo.page + 1 : undefined),
    enabled: Boolean(projectId),
    refetchInterval: 5_000,
  });
  const pages = query.data?.pages;
  const items = useMemo(() => pages?.flatMap((page) => page.items), [pages]);
  return {
    ...query,
    items,
    hasOlder: Boolean(query.hasNextPage),
    loadOlder: () => void query.fetchNextPage(),
    isLoadingOlder: query.isFetchingNextPage,
  };
}

export function useArtifactQuery(artifactId: string | undefined) {
  return useQuery({
    queryKey: artifactId ? queryKeys.artifact(artifactId) : ["artifacts", "missing"],
    queryFn: () => getArtifact(artifactId ?? ""),
    enabled: Boolean(artifactId),
  });
}

export function useArtifactAccessLinkMutation() {
  return useMutation({
    mutationFn: (artifactId: string) => getArtifactAccessLink(artifactId),
  });
}

export function useArtifactContentMutation() {
  return useMutation({
    mutationFn: (artifactId: string) => getArtifactContent(artifactId),
  });
}

export function useVersionPreferencesQuery(projectId: string | undefined) {
  return useQuery({
    queryKey: projectId ? queryKeys.versionPreferences(projectId) : ["version-preferences", "missing"],
    queryFn: () => listVersionPreferences(projectId ?? ""),
    enabled: Boolean(projectId),
  });
}

export function useSetVersionPreferenceMutation() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (input: { projectId: string; family: VersionPreferenceFamily; artifactId: string }) =>
      setVersionPreference(input.projectId, {
        family: input.family,
        artifactId: input.artifactId,
      }),
    onSuccess: async (_data, input) => {
      await queryClient.invalidateQueries({ queryKey: queryKeys.versionPreferences(input.projectId) });
    },
  });
}

export function useSaveRevisionMutation() {
  return useMutation({
    mutationFn: (input: { projectId: string; sourceArtifactId: string; text: string }) =>
      saveRevision(input.projectId, {
        sourceArtifactId: input.sourceArtifactId,
        text: input.text,
      }),
  });
}

export function usePrimaryArtifactQuery(generationJobId: string | undefined) {
  return useQuery({
    queryKey: generationJobId
      ? ["generation-jobs", generationJobId, "primary-artifact"]
      : ["generation-jobs", "missing", "primary-artifact"],
    queryFn: () => getPrimaryArtifact(generationJobId ?? ""),
    enabled: Boolean(generationJobId),
  });
}

export function usePrimaryArtifactAccessLinkMutation() {
  return useMutation({
    mutationFn: (generationJobId: string) => getPrimaryArtifactAccessLink(generationJobId),
  });
}

export function useSlideDeckQuery(artifactId: string | undefined) {
  return useQuery({
    queryKey: artifactId ? ["slide-deck", artifactId] : ["slide-deck", "missing"],
    queryFn: () => getSlideDeck(artifactId ?? ""),
    enabled: Boolean(artifactId),
    staleTime: Infinity,
    retry: false,
  });
}

export function useReviseSlideDeckMutation() {
  return useMutation({
    mutationFn: (input: { projectId: string; baseArtifactId: string; change: DeckRevisionInput }) =>
      reviseSlideDeck(input.projectId, input.baseArtifactId, input.change),
  });
}

const deckDraftKey = (projectId: string) => ["projects", projectId, "deck-draft"] as const;

/** The lesson's unsaved slide changes, or null. */
export function useDeckDraftQuery(projectId: string | undefined) {
  return useQuery({
    queryKey: projectId ? deckDraftKey(projectId) : ["deck-draft", "missing"],
    queryFn: () => getDeckDraft(projectId ?? ""),
    enabled: Boolean(projectId),
    retry: false,
  });
}

export function useDeckDraftMutations(projectId: string) {
  const queryClient = useQueryClient();
  const setDraft = (draft: Awaited<ReturnType<typeof getDeckDraft>>) =>
    queryClient.setQueryData(deckDraftKey(projectId), draft);

  return {
    change: useMutation({
      mutationFn: (input: { baseArtifactId: string; change: DeckRevisionInput }) =>
        changeDeckDraft(projectId, input.baseArtifactId, input.change),
      onSuccess: setDraft,
    }),
    candidates: useMutation({
      mutationFn: (input: { baseArtifactId: string; index: number; instruction: string; part?: string }) =>
        getDeckCandidates(projectId, input.baseArtifactId, input),
    }),
    undo: useMutation({ mutationFn: () => undoDeckDraft(projectId), onSuccess: setDraft }),
    redo: useMutation({ mutationFn: () => redoDeckDraft(projectId), onSuccess: setDraft }),
    save: useMutation({ mutationFn: () => saveDeckDraft(projectId), onSuccess: () => setDraft(null) }),
    discard: useMutation({ mutationFn: () => discardDeckDraft(projectId), onSuccess: () => setDraft(null) }),
  };
}

const deckSettingsKey = (projectId: string) => ["projects", projectId, "deck-settings"] as const;

export function useDeckSettingsQuery(projectId: string | undefined) {
  return useQuery({
    queryKey: projectId ? deckSettingsKey(projectId) : ["deck-settings", "missing"],
    queryFn: () => getDeckSettings(projectId ?? ""),
    enabled: Boolean(projectId),
  });
}

export function useSaveDeckSettingsMutation(projectId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (autoSave: boolean) => saveDeckSettings(projectId, { autoSave }),
    onMutate: (autoSave) => queryClient.setQueryData(deckSettingsKey(projectId), { autoSave }),
    onSuccess: (settings) => queryClient.setQueryData(deckSettingsKey(projectId), settings),
    onError: () => queryClient.invalidateQueries({ queryKey: deckSettingsKey(projectId) }),
  });
}
