import { useMutation, useQuery } from "@tanstack/react-query";

import { queryKeys } from "@/services/api/query-keys";
import {
  getKnowledgeBaseDetail,
  listKnowledgeBases,
  type KnowledgeBaseDetail,
  type KnowledgeBaseSummaryItem,
} from "@/features/knowledge/knowledge-data";
import { toggleKnowledgeProjectBinding } from "@/features/knowledge/knowledge-binding";

export function useKnowledgeBasesQuery() {
  return useQuery({
    queryKey: queryKeys.knowledgeBases,
    queryFn: async (): Promise<KnowledgeBaseSummaryItem[]> => listKnowledgeBases(),
  });
}

export function useKnowledgeBaseDetailQuery(knowledgeId: string | undefined) {
  return useQuery({
    queryKey: knowledgeId
      ? queryKeys.knowledgeBase(knowledgeId)
      : (["knowledge", "missing"] as const),
    queryFn: async (): Promise<KnowledgeBaseDetail | null> =>
      getKnowledgeBaseDetail(knowledgeId ?? ""),
    enabled: Boolean(knowledgeId),
  });
}

export function useToggleKnowledgeBindingMutation() {
  return useMutation({
    mutationFn: (input: { knowledgeId: string; projectId: string }) =>
      Promise.resolve(toggleKnowledgeProjectBinding(input.knowledgeId, input.projectId)),
  });
}
