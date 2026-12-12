import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import {
  createProjectParseJob,
  getParseJob,
  listProjectParseJobs,
  updateParseJob,
} from "@/services/api/parse-jobs-service";
import { queryKeys } from "@/services/api/query-keys";
import type {
  ParseJobCreateInput,
  ParseJobListParams,
  ParseJobUpdateInput,
} from "@/services/api/types";

export function useProjectParseJobsQuery(
  projectId: string | undefined,
  params?: ParseJobListParams,
) {
  const filterKey = JSON.stringify(params ?? {});

  return useQuery({
    queryKey: projectId ? [...queryKeys.parseJobs(projectId), filterKey] : ["parse-jobs", "missing"],
    queryFn: () => listProjectParseJobs(projectId ?? "", params),
    enabled: Boolean(projectId),
    refetchInterval: (query) => {
      const items = query.state.data?.items ?? [];
      return items.some((item) => item.status === "PENDING" || item.status === "RUNNING")
        ? 3_000
        : false;
    },
  });
}

export function useParseJobQuery(parseJobId: string | undefined) {
  return useQuery({
    queryKey: parseJobId ? queryKeys.parseJob(parseJobId) : ["parse-job", "missing"],
    queryFn: () => getParseJob(parseJobId ?? ""),
    enabled: Boolean(parseJobId),
    refetchInterval: (query) => {
      const status = query.state.data?.status;
      return status === "PENDING" || status === "RUNNING" ? 3_000 : false;
    },
  });
}

export function useCreateParseJobMutation() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (input: ParseJobCreateInput) => createProjectParseJob(input),
    onSuccess: async (job) => {
      await queryClient.invalidateQueries({ queryKey: queryKeys.parseJobs(job.projectId) });
      await queryClient.invalidateQueries({ queryKey: queryKeys.materials(job.projectId) });
      await queryClient.invalidateQueries({ queryKey: ["projects", job.projectId, "fragments"] });
      await queryClient.invalidateQueries({ queryKey: queryKeys.project(job.projectId) });
      await queryClient.invalidateQueries({ queryKey: queryKeys.knowledgeBase(job.projectId) });
      await queryClient.invalidateQueries({ queryKey: queryKeys.knowledgeBases });
    },
  });
}

export function useUpdateParseJobMutation(projectId: string | undefined) {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (input: { parseJobId: string; data: ParseJobUpdateInput }) =>
      updateParseJob(input.parseJobId, input.data),
    onSuccess: async (job) => {
      await queryClient.invalidateQueries({
        queryKey: projectId ? queryKeys.parseJobs(projectId) : ["parse-jobs"],
      });
      await queryClient.invalidateQueries({ queryKey: queryKeys.materials(job.projectId) });
      await queryClient.invalidateQueries({ queryKey: ["projects", job.projectId, "fragments"] });
      await queryClient.invalidateQueries({ queryKey: queryKeys.project(job.projectId) });
      queryClient.setQueryData(queryKeys.parseJob(job.id), job);
    },
  });
}
