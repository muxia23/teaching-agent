import { isDemoMode } from "@/lib/env";
import { ApiError } from "@/services/api/api-error";
import { httpRequest } from "@/services/api/http-client";
import type { SuccessEnvelope } from "@/services/api/types";

export type MoodlePublication = {
  id: string | null;
  projectId: string;
  moodleCourseId: number | null;
  courseUrl: string | null;
  status: string;
  fileNames: string | null;
  errorMessage: string | null;
  createdAt: string | null;
};

function emptyPublication(projectId: string): MoodlePublication {
  return {
    id: null,
    projectId,
    moodleCourseId: null,
    courseUrl: null,
    status: "NONE",
    fileNames: null,
    errorMessage: null,
    createdAt: null,
  };
}

export async function getMoodlePublication(projectId: string) {
  if (isDemoMode) {
    return emptyPublication(projectId);
  }

  const response = await httpRequest<SuccessEnvelope<MoodlePublication>>(
    `/projects/${projectId}/moodle-publications`,
  );
  return response.data;
}

export async function publishToMoodle(projectId: string) {
  if (isDemoMode) {
    throw new ApiError("Moodle is not connected.", 503);
  }

  const response = await httpRequest<SuccessEnvelope<MoodlePublication>>(
    `/projects/${projectId}/moodle-publications`,
    { method: "POST" },
  );
  return response.data;
}
