import { isDemoMode } from "@/lib/env";
import { httpRequest, toJsonBody } from "@/services/api/http-client";
import type {
  PageData,
  ParseJobCreateInput,
  ParseJobDetail,
  ParseJobListParams,
  ParseJobSummary,
  ParseJobUpdateInput,
  SuccessEnvelope,
} from "@/services/api/types";
import {
  demoCreateParseJob,
  demoGetParseJob,
  demoListParseJobs,
  demoUpdateParseJob,
} from "@/services/demo/demo-data";

function buildParseJobsQueryString(params: ParseJobListParams | undefined) {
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

  if (params.status) {
    searchParams.set("status", params.status);
  }

  if (params.materialId) {
    searchParams.set("materialId", params.materialId);
  }

  const queryString = searchParams.toString();
  return queryString ? `?${queryString}` : "";
}

export async function listProjectParseJobs(projectId: string, params?: ParseJobListParams) {
  if (isDemoMode) {
    return demoListParseJobs(projectId);
  }

  const response = await httpRequest<SuccessEnvelope<PageData<ParseJobSummary>>>(
    `/projects/${projectId}/parse-jobs${buildParseJobsQueryString(params)}`,
  );
  return response.data;
}

export async function createProjectParseJob(input: ParseJobCreateInput) {
  if (isDemoMode) {
    return demoCreateParseJob(input);
  }

  const response = await httpRequest<SuccessEnvelope<ParseJobDetail>>(
    `/projects/${input.projectId}/parse-jobs`,
    {
      method: "POST",
      ...toJsonBody({
        materialIds: input.materialIds,
        parseMode: input.parseMode,
        options: input.options,
      }),
    },
  );
  return response.data;
}

export async function getParseJob(parseJobId: string) {
  if (isDemoMode) {
    return demoGetParseJob(parseJobId);
  }

  const response = await httpRequest<SuccessEnvelope<ParseJobDetail>>(`/parse-jobs/${parseJobId}`);
  return response.data;
}

export async function updateParseJob(parseJobId: string, input: ParseJobUpdateInput) {
  if (isDemoMode) {
    return demoUpdateParseJob(parseJobId, input);
  }

  const response = await httpRequest<SuccessEnvelope<ParseJobDetail>>(`/parse-jobs/${parseJobId}`, {
    method: "PATCH",
    ...toJsonBody(input),
  });
  return response.data;
}
