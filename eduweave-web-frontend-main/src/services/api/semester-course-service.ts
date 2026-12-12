import { httpRequest } from "@/services/api/http-client";
import type { Project, SuccessEnvelope } from "@/services/api/types";

export const outlineLayouts = [
  "cover",
  "agenda",
  "section",
  "content",
  "two_column",
  "diagram",
  "exercise",
  "summary",
  "closing",
] as const;

export type OutlineLayout = (typeof outlineLayouts)[number];
export type OutlineSlide = {
  index: number;
  layout: OutlineLayout;
  title: string;
  points: string[];
  notes?: string;
};

export type LessonOutline = {
  deckTitle: string;
  language: "en";
  slides: OutlineSlide[];
};

export type CourseLessonOutline = {
  courseId: string;
  courseName: string;
  week: number;
  topic: string;
  outline: LessonOutline;
  revision: number;
};

export type CourseStatus =
  | "PARSING"
  | "PARSE_FAILED"
  | "REVIEW"
  | "DRAFTING"
  | "DRAFT_FAILED"
  | "READY";

export type CourseSummary = {
  id: string;
  name: string;
  semester: string;
  status: CourseStatus;
};

export type CourseDetail = CourseSummary & {
  sourceName: string;
  sourceText: string;
  goals: { objectives: string[]; weeks: { week: number; topic: string }[] } | null;
  taskId: string | null;
  errorMessage: string | null;
  weeks: { week: number; topic: string; projectId: string | null; edited: boolean }[];
  /** Hidden project holding the course materials every lesson searches; null until first opened. */
  libraryProjectId: string | null;
};

export const semesterQueryKeys = {
  list: ["semester-courses"] as const,
  course: (id: string) => ["semester-courses", id] as const,
  lesson: (projectId: string) => ["course-lesson-outline", projectId] as const,
};

export async function listSemesterCourses() {
  const response = await httpRequest<SuccessEnvelope<CourseSummary[]>>("/courses");
  return response.data;
}

export async function getSemesterCourse(id: string) {
  const response = await httpRequest<SuccessEnvelope<CourseDetail>>(`/courses/${id}`);
  return response.data;
}

export async function importSemesterCourse(body: FormData) {
  const response = await httpRequest<SuccessEnvelope<CourseDetail>>("/courses", {
    method: "POST",
    body,
  });
  return response.data;
}

export async function startSemesterTask(id: string, task: "goal-jobs" | "outline-jobs") {
  const response = await httpRequest<SuccessEnvelope<CourseDetail>>(`/courses/${id}/${task}`, {
    method: "POST",
  });
  return response.data;
}

export async function openCourseWeek(id: string, week: number) {
  const response = await httpRequest<SuccessEnvelope<Project>>(
    `/courses/${id}/weeks/${week}/lesson`,
    { method: "POST" },
  );
  return response.data;
}

/** Opens the course library (created on first use) so materials can be uploaded to it. */
export async function openCourseLibrary(id: string) {
  const response = await httpRequest<SuccessEnvelope<Project>>(`/courses/${id}/library`, {
    method: "POST",
  });
  return response.data;
}

export async function getCourseLessonOutline(projectId: string, signal: AbortSignal) {
  const response = await httpRequest<SuccessEnvelope<CourseLessonOutline | null>>(
    `/projects/${projectId}/lesson-outline`,
    { signal },
  );
  return response.data ?? null;
}
