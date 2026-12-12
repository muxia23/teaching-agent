import { apiMockToken, isApifoxMock, isDemoMode } from "@/lib/env";
import { httpRequest, toJsonBody } from "@/services/api/http-client";
import { inferMaterialType } from "@/services/api/material-type";
import type {
  AccessLink,
  MaterialCreateInput,
  MaterialDetail,
  MaterialListParams,
  MaterialSummary,
  MaterialUpdateInput,
  PageData,
  SuccessEnvelope,
} from "@/services/api/types";
import {
  demoCreateMaterial,
  demoGetMaterial,
  demoGetMaterialAccessLink,
  demoListMaterials,
} from "@/services/demo/demo-data";

function buildMaterialsQueryString(params: MaterialListParams | undefined) {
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

  if (params.fileType) {
    searchParams.set("fileType", params.fileType);
  }

  if (params.parseStatus) {
    searchParams.set("parseStatus", params.parseStatus);
  }

  const queryString = searchParams.toString();
  return queryString ? `?${queryString}` : "";
}

export async function listProjectMaterials(projectId: string, params?: MaterialListParams) {
  if (isDemoMode) {
    return demoListMaterials(projectId);
  }

  const response = await httpRequest<SuccessEnvelope<PageData<MaterialSummary>>>(
    `/projects/${projectId}/materials${buildMaterialsQueryString(params)}`,
  );
  return response.data;
}

export async function getMaterial(materialId: string) {
  if (isDemoMode) {
    return demoGetMaterial(materialId);
  }

  const response = await httpRequest<SuccessEnvelope<MaterialDetail>>(`/materials/${materialId}`);
  return response.data;
}

export async function getMaterialAccessLink(materialId: string) {
  if (isDemoMode) {
    return demoGetMaterialAccessLink(materialId);
  }

  const response = await httpRequest<SuccessEnvelope<AccessLink>>(
    `/materials/${materialId}/access-link`,
  );
  return response.data;
}

export async function updateMaterial(materialId: string, input: MaterialUpdateInput) {
  if (isDemoMode) {
    return {
      ...(await demoGetMaterial(materialId)),
      ...input,
      updatedAt: new Date().toISOString(),
    } satisfies MaterialDetail;
  }

  const response = await httpRequest<SuccessEnvelope<MaterialDetail>>(`/materials/${materialId}`, {
    method: "PATCH",
    ...toJsonBody(input),
  });

  return response.data;
}

export async function deleteMaterial(materialId: string) {
  if (isDemoMode) {
    return;
  }

  await httpRequest<void>(`/materials/${materialId}`, {
    method: "DELETE",
  });
}

export async function createProjectMaterial(input: MaterialCreateInput) {
  if (isDemoMode) {
    return demoCreateMaterial(input);
  }

  const formData = new FormData();
  formData.set("file", input.file);

  if (input.title) {
    formData.set("title", input.title);
  }

  if (input.description) {
    formData.set("description", input.description);
  }

  if (input.language) {
    formData.set("language", input.language);
  }

  if (input.versionLabel) {
    formData.set("versionLabel", input.versionLabel);
  }

  input.tags?.forEach((tag) => formData.append("tags", tag));
  formData.set("sourceType", "UPLOAD");

  const materialType = inferMaterialType({
    fileName: input.file.name,
    mimeType: input.file.type,
  });

  if (materialType) {
    formData.set("materialType", materialType);
  }

  if (isApifoxMock && apiMockToken) {
    formData.set("apifoxToken", apiMockToken);
  }

  const response = await httpRequest<SuccessEnvelope<MaterialDetail>>(
    `/projects/${input.projectId}/materials`,
    {
      method: "POST",
      body: formData,
    },
  );

  return response.data;
}
