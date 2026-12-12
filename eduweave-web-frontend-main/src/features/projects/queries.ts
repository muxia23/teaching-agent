import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import {
  createProject,
  deleteProject,
  getProject,
  listProjects,
  updateProject,
} from "@/services/api/projects-service";
import { queryKeys } from "@/services/api/query-keys";
import type { ProjectCreateInput, ProjectListParams, ProjectUpdateInput } from "@/services/api/types";

export function useProjectsQuery(params?: ProjectListParams) {
  const filterKey = JSON.stringify(params ?? {});

  return useQuery({
    queryKey: [...queryKeys.projects, filterKey],
    queryFn: () => listProjects(params),
  });
}

export function useProjectQuery(projectId: string | undefined) {
  return useQuery({
    queryKey: projectId ? queryKeys.project(projectId) : ["projects", "missing"],
    queryFn: () => getProject(projectId ?? ""),
    enabled: Boolean(projectId),
  });
}

export function useCreateProjectMutation() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (input: ProjectCreateInput) => createProject(input),
    onSuccess: async (project) => {
      await queryClient.invalidateQueries({ queryKey: queryKeys.projects });
      queryClient.setQueryData(queryKeys.project(project.id), project);
    },
  });
}

export function useUpdateProjectMutation(projectId: string | undefined) {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (input: ProjectUpdateInput) => updateProject(projectId ?? "", input),
    onSuccess: async (project) => {
      if (!project) {
        return;
      }

      await queryClient.invalidateQueries({ queryKey: queryKeys.projects });
      queryClient.setQueryData(queryKeys.project(project.id), project);
    },
  });
}

export function useBulkUpdateProjectsMutation() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (input: Array<{ projectId: string; data: ProjectUpdateInput }>) =>
      Promise.all(input.map((item) => updateProject(item.projectId, item.data))),
    onSuccess: async (projects) => {
      await queryClient.invalidateQueries({ queryKey: queryKeys.projects });

      projects.filter(Boolean).forEach((project) => {
        queryClient.setQueryData(queryKeys.project(project!.id), project);
      });
    },
  });
}

export function useDeleteProjectMutation() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (projectId: string) => deleteProject(projectId),
    onSuccess: async (_, projectId) => {
      queryClient.removeQueries({ queryKey: queryKeys.project(projectId) });
      await queryClient.invalidateQueries({ queryKey: queryKeys.projects });
    },
  });
}

export function useBulkDeleteProjectsMutation() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (projectIds: string[]) => Promise.all(projectIds.map((projectId) => deleteProject(projectId))),
    onSuccess: async (_, projectIds) => {
      projectIds.forEach((projectId) => {
        queryClient.removeQueries({ queryKey: queryKeys.project(projectId) });
      });
      await queryClient.invalidateQueries({ queryKey: queryKeys.projects });
    },
  });
}
