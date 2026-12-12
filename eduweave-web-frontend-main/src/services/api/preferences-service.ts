import { httpRequest, toJsonBody } from "@/services/api/http-client";
import type { SuccessEnvelope } from "@/services/api/types";

export type PreferenceCategory =
  | "density"
  | "structure"
  | "examples"
  | "interaction"
  | "language"
  | "visual"
  | "method"
  | "other";

export type TeacherPreference = {
  id: string;
  /** Null when the preference applies to all of the teacher's lessons. */
  courseId: string | null;
  courseName: string | null;
  category: PreferenceCategory;
  statement: string;
  sourceText: string | null;
  active: boolean;
  hits: number;
  updatedAt: string;
};

export type PreferenceCandidate = {
  id: string;
  /** Course of the lesson the teacher was working on; null outside a course. */
  courseId: string | null;
  courseName: string | null;
  category: PreferenceCategory;
  statement: string;
  sourceText: string | null;
  relation: "NEW" | "CONFLICT" | "REFINE";
  /** The saved preference this one conflicts with or refines. */
  related: TeacherPreference | null;
  createdAt: string;
};

export type PreferenceOverview = {
  preferences: TeacherPreference[];
  pending: PreferenceCandidate[];
};

export type CandidateAction = "ACCEPT" | "ACCEPT_COURSE" | "REJECT";

export const preferenceQueryKeys = {
  overview: ["teacher-preferences"] as const,
};

export async function getPreferences() {
  const response = await httpRequest<SuccessEnvelope<PreferenceOverview>>("/preferences");
  return response.data;
}

/** Sends what the teacher just wrote; returns a suggestion to show now, or null. */
export async function sendPreferenceSignal(body: {
  projectId: string;
  text: string;
  source: "revision" | "generation";
}) {
  const response = await httpRequest<SuccessEnvelope<PreferenceCandidate | null>>("/preferences/signals", {
    method: "POST",
    ...toJsonBody(body),
  });
  return response.data ?? null;
}

export async function resolvePreferenceCandidate(id: string, action: CandidateAction) {
  const response = await httpRequest<SuccessEnvelope<PreferenceOverview>>(
    `/preference-candidates/${id}/resolve`,
    { method: "POST", ...toJsonBody({ action }) },
  );
  return response.data;
}

export async function updatePreference(id: string, body: { statement: string; active: boolean }) {
  const response = await httpRequest<SuccessEnvelope<PreferenceOverview>>(`/preferences/${id}`, {
    method: "PUT",
    ...toJsonBody(body),
  });
  return response.data;
}

export async function deletePreference(id: string) {
  const response = await httpRequest<SuccessEnvelope<PreferenceOverview>>(`/preferences/${id}`, {
    method: "DELETE",
  });
  return response.data;
}
