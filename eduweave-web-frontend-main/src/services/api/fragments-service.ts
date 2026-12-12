import { isDemoMode } from "@/lib/env";
import { httpRequest } from "@/services/api/http-client";
import type {
  FragmentExportRequest,
  FragmentExportResult,
  FragmentDetail,
  FragmentSearchParams,
  FragmentSummary,
  PageData,
  SuccessEnvelope,
} from "@/services/api/types";
import { demoGetFragment, demoListFragments } from "@/services/demo/demo-data";

function buildFragmentQueryString(params: FragmentSearchParams | undefined) {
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

  if (params.materialId) {
    searchParams.set("materialId", params.materialId);
  }

  if (params.fragmentType) {
    searchParams.set("fragmentType", params.fragmentType);
  }

  if (params.anchorType) {
    searchParams.set("anchorType", params.anchorType);
  }

  const queryString = searchParams.toString();
  return queryString ? `?${queryString}` : "";
}

export async function listProjectFragments(projectId: string, params?: FragmentSearchParams) {
  if (isDemoMode) {
    return demoListFragments(projectId, params);
  }

  const response = await httpRequest<SuccessEnvelope<PageData<FragmentSummary>>>(
    `/projects/${projectId}/fragments${buildFragmentQueryString(params)}`,
  );

  return response.data;
}

export async function getFragment(fragmentId: string) {
  if (isDemoMode) {
    return demoGetFragment(fragmentId);
  }

  const response = await httpRequest<SuccessEnvelope<FragmentDetail>>(`/fragments/${fragmentId}`);
  return response.data;
}

export async function exportProjectFragments(projectId: string, input: FragmentExportRequest) {
  if (isDemoMode) {
    const exported = {
      fileName: `${input.fileName ?? "project-fragments"}.${input.format}`,
      contentType: input.format === "json" ? "application/json" : "text/plain",
      format: input.format,
      content:
        input.format === "json"
          ? JSON.stringify(
              {
                projectId,
                materialIds: input.materialIds ?? [],
                fragmentIds: input.fragmentIds ?? [],
                includeMetadata: input.includeMetadata ?? true,
              },
              null,
              2,
            )
          : `project=${projectId}\nmaterials=${(input.materialIds ?? []).join(",")}\nfragments=${(input.fragmentIds ?? []).join(",")}`,
    } satisfies FragmentExportResult;

    return exported;
  }

  const response = await httpRequest<SuccessEnvelope<FragmentExportResult>>(
    `/projects/${projectId}/fragments/export`,
    {
      method: "POST",
      body: JSON.stringify(input),
      headers: {
        "Content-Type": "application/json",
      },
    },
  );

  return response.data;
}
