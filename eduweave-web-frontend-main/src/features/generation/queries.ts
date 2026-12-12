import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import {
  createProjectGenerationJob,
  getGenerationJob,
  listGenerationJobArtifacts,
  listGenerationJobSources,
  listProjectGenerationJobs,
  updateGenerationJob,
} from "@/services/api/generation-service";
import { queryKeys } from "@/services/api/query-keys";
import type {
  GenerationJobCreateInput,
  GenerationJobDetail,
  GenerationJobListParams,
  GenerationJobSummary,
  GenerationJobUpdateInput,
  PageData,
} from "@/services/api/types";

const activeGenerationPollingMs = 900;
const idleGenerationPollingMs = 15_000;

function hasActiveGenerationJob(items?: GenerationJobSummary[]) {
  return items?.some((item) => item.status === "PENDING" || item.status === "RUNNING") ?? false;
}

export function useProjectGenerationJobsQuery(
  projectId: string | undefined,
  params?: GenerationJobListParams,
) {
  const filterKey = JSON.stringify(params ?? {});

  return useQuery({
    queryKey: projectId
      ? [...queryKeys.generationJobs(projectId), filterKey]
      : ["generation-jobs", "missing"],
    queryFn: () => listProjectGenerationJobs(projectId ?? "", params),
    enabled: Boolean(projectId),
    refetchInterval: (query) =>
      hasActiveGenerationJob((query.state.data as PageData<GenerationJobSummary> | undefined)?.items)
        ? activeGenerationPollingMs
        : idleGenerationPollingMs,
  });
}

export function useGenerationJobQuery(generationJobId: string | undefined) {
  return useQuery({
    queryKey: generationJobId
      ? queryKeys.generationJob(generationJobId)
      : ["generation-jobs", "missing"],
    queryFn: () => getGenerationJob(generationJobId ?? ""),
    enabled: Boolean(generationJobId),
    refetchInterval: (query) => {
      const job = query.state.data as GenerationJobDetail | undefined;
      return job && (job.status === "PENDING" || job.status === "RUNNING")
        ? activeGenerationPollingMs
        : false;
    },
  });
}

export function useGenerationJobSourcesQuery(generationJobId: string | undefined) {
  return useQuery({
    queryKey: generationJobId
      ? queryKeys.generationJobSources(generationJobId)
      : ["generation-jobs", "missing", "sources"],
    queryFn: () => listGenerationJobSources(generationJobId ?? ""),
    enabled: Boolean(generationJobId),
  });
}

export function useGenerationJobArtifactsQuery(generationJobId: string | undefined) {
  return useQuery({
    queryKey: generationJobId
      ? queryKeys.generationJobArtifacts(generationJobId)
      : ["generation-jobs", "missing", "artifacts"],
    queryFn: () => listGenerationJobArtifacts(generationJobId ?? ""),
    enabled: Boolean(generationJobId),
    refetchInterval: activeGenerationPollingMs,
  });
}

export function useCreateGenerationJobMutation() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (input: GenerationJobCreateInput) => createProjectGenerationJob(input),
    onSuccess: async (job) => {
      await queryClient.invalidateQueries({ queryKey: queryKeys.generationJobs(job.projectId) });
      await queryClient.invalidateQueries({ queryKey: queryKeys.artifacts(job.projectId) });
      await queryClient.invalidateQueries({ queryKey: queryKeys.project(job.projectId) });
    },
  });
}

export function useUpdateGenerationJobMutation(projectId: string | undefined) {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (input: { generationJobId: string; data: GenerationJobUpdateInput }) =>
      updateGenerationJob(input.generationJobId, input.data),
    onSuccess: async (job) => {
      queryClient.setQueryData(queryKeys.generationJob(job.id), job);
      await queryClient.invalidateQueries({
        queryKey: projectId ? queryKeys.generationJobs(projectId) : ["generation-jobs"],
      });
      await queryClient.invalidateQueries({ queryKey: queryKeys.artifacts(job.projectId) });
      await queryClient.invalidateQueries({ queryKey: queryKeys.project(job.projectId) });
    },
  });
}
