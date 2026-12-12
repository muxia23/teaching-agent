import { isDemoMode } from "@/lib/env";
import { httpRequest, toJsonBody } from "@/services/api/http-client";
import type {
  PageData,
  Project,
  ProjectCreateInput,
  ProjectListParams,
  ProjectUpdateInput,
  SuccessEnvelope,
} from "@/services/api/types";
import {
  demoCreateProject,
  demoDeleteProject,
  demoGetProject,
  demoListProjects,
  demoUpdateProject,
} from "@/services/demo/demo-data";

function buildProjectsQueryString(params: ProjectListParams | undefined) {
  const searchParams = new URLSearchParams();

  if (!params) {
    return "";
  }

  if (params.page) {
    searchParams.set("page", `${params.page}`);
  }

  if (params.pageSize) {
    searchParams.set("pageSize", `${params.pageSize}`);
  }

  if (params.sortDirection) {
    searchParams.set("sortDirection", params.sortDirection);
  }

  if (params.keyword) {
    searchParams.set("keyword", params.keyword);
  }

  if (params.status) {
    searchParams.set("status", params.status);
  }

  if (params.subject) {
    searchParams.set("subject", params.subject);
  }

  if (params.gradeLevel) {
    searchParams.set("gradeLevel", params.gradeLevel);
  }

  if (params.organizationId) {
    searchParams.set("organizationId", params.organizationId);
  }

  if (params.scope) {
    searchParams.set("scope", params.scope);
  }

  const queryString = searchParams.toString();
  return queryString ? `?${queryString}` : "";
}

export async function listProjects(params?: ProjectListParams) {
  if (isDemoMode) {
    return demoListProjects();
  }

  const response = await httpRequest<SuccessEnvelope<PageData<Project>>>(
    `/projects${buildProjectsQueryString(params)}`,
  );
  return response.data;
}

export async function getProject(projectId: string) {
  if (isDemoMode) {
    return demoGetProject(projectId);
  }

  const response = await httpRequest<SuccessEnvelope<Project>>(`/projects/${projectId}`);
  return response.data;
}

export async function createProject(input: ProjectCreateInput) {
  if (isDemoMode) {
    return demoCreateProject(input);
  }

  const response = await httpRequest<SuccessEnvelope<Project>>("/projects", {
    method: "POST",
    ...toJsonBody(input),
  });

  return response.data;
}

export async function updateProject(projectId: string, input: ProjectUpdateInput) {
  if (isDemoMode) {
    return demoUpdateProject(projectId, input);
  }

  const response = await httpRequest<SuccessEnvelope<Project>>(`/projects/${projectId}`, {
    method: "PATCH",
    ...toJsonBody(input),
  });

  return response.data;
}

export async function deleteProject(projectId: string) {
  if (isDemoMode) {
    return demoDeleteProject(projectId);
  }

  await httpRequest<void>(`/projects/${projectId}`, {
    method: "DELETE",
  });
}
