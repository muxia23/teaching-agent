import {
  generationCreateDisabledMessage,
  isDemoMode,
  isGenerationCreateDisabled,
} from "@/lib/env";
import { ApiError } from "@/services/api/api-error";
import { buildGenerationJobRequest } from "@/services/api/generation-request";
import { httpRequest, toJsonBody } from "@/services/api/http-client";
import type {
  AccessLink,
  ArtifactSummary,
  GenerationJobCreateInput,
  GenerationJobDetail,
  GenerationJobListParams,
  GenerationJobUpdateInput,
  GenerationSourceSummary,
  GenerationJobSummary,
  GenerationSourceDetail,
  GenerationSourceUploadInput,
  PageData,
  SuccessEnvelope,
} from "@/services/api/types";
import {
  demoCreateGenerationJob,
  demoGetGenerationJob,
  demoListGenerationJobArtifacts,
  demoListGenerationJobSources,
  demoListGenerationJobs,
} from "@/services/demo/demo-data";

function buildGenerationJobsQueryString(params: GenerationJobListParams | undefined) {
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

  if (params.jobType) {
    searchParams.set("jobType", params.jobType);
  }

  if (params.outputType) {
    searchParams.set("outputType", params.outputType);
  }

  const queryString = searchParams.toString();
  return queryString ? `?${queryString}` : "";
}

export async function listProjectGenerationJobs(projectId: string, params?: GenerationJobListParams) {
  if (isDemoMode) {
    return demoListGenerationJobs(projectId);
  }

  const response = await httpRequest<SuccessEnvelope<PageData<GenerationJobSummary>>>(
    `/projects/${projectId}/generation-jobs${buildGenerationJobsQueryString(params)}`,
  );

  return response.data;
}

export async function getGenerationJob(generationJobId: string) {
  if (isDemoMode) {
    return demoGetGenerationJob(generationJobId);
  }

  const response = await httpRequest<SuccessEnvelope<GenerationJobDetail>>(
    `/generation-jobs/${generationJobId}`,
  );

  return response.data;
}

export async function updateGenerationJob(
  generationJobId: string,
  input: GenerationJobUpdateInput,
) {
  if (isDemoMode) {
    return {
      ...(await demoGetGenerationJob(generationJobId)),
      status: input.desiredStatus,
      progress: 100,
      updatedAt: new Date().toISOString(),
    } satisfies GenerationJobDetail;
  }

  const response = await httpRequest<SuccessEnvelope<GenerationJobDetail>>(
    `/generation-jobs/${generationJobId}`,
    {
      method: "PATCH",
      ...toJsonBody(input),
    },
  );

  return response.data;
}

export async function listGenerationJobSources(generationJobId: string) {
  if (isDemoMode) {
    return demoListGenerationJobSources(generationJobId);
  }

  const response = await httpRequest<SuccessEnvelope<PageData<GenerationSourceSummary>>>(
    `/generation-jobs/${generationJobId}/sources`,
  );

  return response.data;
}

export async function uploadGenerationSource(input: GenerationSourceUploadInput) {
  if (isDemoMode) {
    return {
      id: crypto.randomUUID(),
      projectId: "demo-project",
      generationJobId: input.generationJobId,
      sourceType: input.sourceType ?? "REFERENCE_MATERIAL",
      fileName: input.fileName ?? input.file?.name ?? "source.txt",
      mimeType: input.file?.type || "text/plain",
      fileSize: input.file?.size ?? 0,
      versionNo: input.versionNo ?? 1,
      checksum: input.checksum,
      status: "PROCESSED",
      note: input.note,
      createdAt: new Date().toISOString(),
    } satisfies GenerationSourceDetail;
  }

  const formData = new FormData();

  if (input.file) {
    formData.set("file", input.file);
  }

  if (input.sourceType) {
    formData.set("sourceType", input.sourceType);
  }

  if (input.fileName) {
    formData.set("fileName", input.fileName);
  }

  if (input.versionNo) {
    formData.set("versionNo", `${input.versionNo}`);
  }

  if (input.checksum) {
    formData.set("checksum", input.checksum);
  }

  if (input.note) {
    formData.set("note", input.note);
  }

  if (input.autoStartRender !== undefined) {
    formData.set("autoStartRender", `${input.autoStartRender}`);
  }

  const response = await httpRequest<SuccessEnvelope<GenerationSourceDetail>>(
    `/generation-jobs/${input.generationJobId}/sources`,
    {
      method: "POST",
      body: formData,
    },
  );

  return response.data;
}

export async function getGenerationSource(generationSourceId: string) {
  if (isDemoMode) {
    return {
      id: generationSourceId,
      projectId: "demo-project",
      generationJobId: "demo-generation-job",
      sourceType: "REFERENCE_MATERIAL",
      fileName: "source.txt",
      mimeType: "text/plain",
      fileSize: 0,
      versionNo: 1,
      status: "PROCESSED",
      createdAt: new Date().toISOString(),
    } satisfies GenerationSourceDetail;
  }

  const response = await httpRequest<SuccessEnvelope<GenerationSourceDetail>>(
    `/generation-sources/${generationSourceId}`,
  );

  return response.data;
}

export async function getGenerationSourceAccessLink(generationSourceId: string) {
  if (isDemoMode) {
    return {
      url: `https://example.com/generation-sources/${generationSourceId}`,
      method: "GET",
      expiresAt: new Date(Date.now() + 30 * 60 * 1000).toISOString(),
    } satisfies AccessLink;
  }

  const response = await httpRequest<SuccessEnvelope<AccessLink>>(
    `/generation-sources/${generationSourceId}/access-link`,
  );

  return response.data;
}

export async function listGenerationJobArtifacts(generationJobId: string) {
  if (isDemoMode) {
    return demoListGenerationJobArtifacts(generationJobId);
  }

  const response = await httpRequest<SuccessEnvelope<PageData<ArtifactSummary>>>(
    `/generation-jobs/${generationJobId}/artifacts`,
  );

  return response.data;
}

export async function createProjectGenerationJob(input: GenerationJobCreateInput) {
  if (isGenerationCreateDisabled) {
    throw new ApiError("Not enough balance to start a new generation task", 402, {
      code: 40201,
      message: "Not enough balance to start a new generation task",
      traceId: "frontend-demo",
      status: 402,
      errorType: "INSUFFICIENT_BALANCE",
      path: `/projects/${input.projectId}/generation-jobs`,
      timestamp: new Date().toISOString(),
      suggestion: generationCreateDisabledMessage,
    });
  }

  if (isDemoMode) {
    return demoCreateGenerationJob(input);
  }

  const request = buildGenerationJobRequest(input);
  const response = await httpRequest<SuccessEnvelope<GenerationJobSummary>>(
    `/projects/${input.projectId}/generation-jobs`,
    {
      method: "POST",
      ...toJsonBody(request),
    },
  );

  if (request.sourceSelection.mode === "UPLOAD") {
    await uploadGenerationSource({
      generationJobId: response.data.id,
      autoStartRender: true,
    });
  }

  return response.data;
}

export type SlideProgressStatus = "PENDING" | "DONE" | "NEEDS_FIX";

export type SlideProgress = {
  /** Planned slides; 0 until the outline is ready. */
  total: number;
  written: number;
  slides: { slideIndex: number; keyPoint?: number | null; title: string; status: SlideProgressStatus }[];
};

/** Slides of a deck job as they are written. */
export async function getSlideProgress(generationJobId: string) {
  const response = await httpRequest<SuccessEnvelope<SlideProgress>>(
    `/generation-jobs/${generationJobId}/slides`,
  );
  return response.data;
}

/** One written slide with its preview SVG (missing when no preview was drawn). */
export async function getSlidePreview(generationJobId: string, index: number) {
  const response = await httpRequest<
    SuccessEnvelope<{ slideIndex: number; title: string; status: SlideProgressStatus; svg?: string | null }>
  >(`/generation-jobs/${generationJobId}/slides/${index}`);
  return response.data;
}
