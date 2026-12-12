import { useMutation, useQuery } from "@tanstack/react-query";

import {
  exportProjectFragments,
  getFragment,
  listProjectFragments,
} from "@/services/api/fragments-service";
import { queryKeys } from "@/services/api/query-keys";
import type { FragmentExportRequest, FragmentSearchParams } from "@/services/api/types";

export function useProjectFragmentsQuery(
  projectId: string | undefined,
  params: FragmentSearchParams | undefined,
) {
  const filterKey = JSON.stringify(params ?? {});

  return useQuery({
    queryKey: projectId ? queryKeys.fragments(projectId, filterKey) : ["fragments", "missing"],
    queryFn: () => listProjectFragments(projectId ?? "", params),
    enabled: Boolean(projectId),
  });
}

export function useFragmentQuery(fragmentId: string | undefined) {
  return useQuery({
    queryKey: fragmentId ? ["fragments", fragmentId] : ["fragment", "missing"],
    queryFn: () => getFragment(fragmentId ?? ""),
    enabled: Boolean(fragmentId),
  });
}

export function useFragmentExportMutation(projectId: string | undefined) {
  return useMutation({
    mutationFn: (input: FragmentExportRequest) => exportProjectFragments(projectId ?? "", input),
  });
}
