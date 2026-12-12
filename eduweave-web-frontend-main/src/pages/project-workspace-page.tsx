import { useQueries, useQuery, useQueryClient } from "@tanstack/react-query";
import { AnimatePresence, m } from "motion/react";
import { useEffect, useMemo, useRef, useState } from "react";
import { Link, useParams } from "react-router-dom";

import { FeedbackBlock } from "@/components/app/feedback-block";
import { LoadingBlock } from "@/components/app/loading-block";
import {
  ewMotionSpring,
  ewPanelVariants,
  ewStaggerContainerVariants,
  ewStaggerItemVariants,
} from "@/components/app/motion-presets";
import { PageScaffold } from "@/components/app/page-scaffold";
import { StatusBadge } from "@/components/app/status-badge";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { Input } from "@/components/ui/input";
import { StepIndicator } from "@/components/ui/step-indicator";
import { Textarea } from "@/components/ui/textarea";
import { useUnderstandInstructionMutation } from "@/features/ai/queries";
import { getArtifactTypeLabel, isInternalArtifact } from "@/features/artifacts/artifact-utils";
import { useProjectArtifactsQuery } from "@/features/artifacts/queries";
import { LessonOutlineEditor } from "@/features/courses/lesson-outline-editor";
import { SlideProgressPanel } from "@/features/generation/slide-progress";
import {
  useCreateGenerationJobMutation,
  useGenerationJobArtifactsQuery,
  useGenerationJobQuery,
  useGenerationJobSourcesQuery,
  useProjectGenerationJobsQuery,
} from "@/features/generation/queries";
import { getKnowledgeIdsBoundToProject } from "@/features/knowledge/knowledge-binding";
import { getKnowledgeBaseDetail } from "@/features/knowledge/knowledge-data";
import { useProjectMaterialsQuery } from "@/features/materials/queries";
import { PublishToMoodle } from "@/features/moodle/publish-to-moodle";
import {
  clarificationFromUnderstanding,
  nextClarificationQuestion,
  type ClarifiedLesson,
  type LessonFieldSnapshot,
} from "@/features/projects/clarification";
import {
  buildRequirementSummary,
  readRequirementDraft,
  saveRequirementDraft,
  requirementNoteForGeneration,
} from "@/features/projects/requirement-draft";
import { usePreferenceSignal } from "@/features/preferences/preference-signal";
import { useProjectQuery } from "@/features/projects/queries";
import { countLabel, formatChineseDate } from "@/lib/format";
import { isApifoxMock, isDemoMode } from "@/lib/env";
import { getErrorMessage } from "@/services/api/api-error";
import { queryKeys } from "@/services/api/query-keys";
import type { GenerationJobStatus, GenerationJobSummary } from "@/services/api/types";
import { parseLineList } from "@/services/api/generation-request";
import { listProjectMaterials } from "@/services/api/materials-service";
import {
  getCourseLessonOutline,
  getSemesterCourse,
  semesterQueryKeys,
  type LessonOutline,
} from "@/services/api/semester-course-service";

/** Slides when the teacher does not choose a number; the backend accepts 20–30 for it. */
const DEFAULT_PAGE_COUNT = 25;
const DEFAULT_DURATION_MINUTES = 90;

type WorkspacePreviewSection = {
  title: string;
  lines: string[];
};

function readDurationMinutes(description: string | undefined, fallback = DEFAULT_DURATION_MINUTES) {
  const match = description?.match(/Duration:\s*(\d+)/i);

  if (!match) {
    return fallback;
  }

  const minutes = Number.parseInt(match[1] ?? "", 10);
  return Number.isFinite(minutes) && minutes > 0 ? minutes : fallback;
}

function lessonStatusLabel(status: string) {
  if (status === "DRAFT") {
    return "Lesson draft";
  }

  if (status === "ACTIVE") {
    return "Lesson active";
  }

  if (status === "ARCHIVED") {
    return "Lesson archived";
  }

  return `Lesson ${status.toLowerCase()}`;
}

function getGenerationJobLabel(status: GenerationJobStatus) {
  if (status === "SUCCEEDED") {
    return "Done";
  }

  if (status === "RUNNING") {
    return "Generating";
  }

  if (status === "FAILED") {
    return "Generation failed";
  }

  if (status === "CANCELED") {
    return "Canceled";
  }

  return "Queued";
}

function getGenerationJobTone(status: GenerationJobStatus) {
  if (status === "SUCCEEDED") {
    return "success" as const;
  }

  if (status === "RUNNING") {
    return "info" as const;
  }

  if (status === "FAILED" || status === "CANCELED") {
    return "danger" as const;
  }

  return "warning" as const;
}

function getGenerationJobTimestamp(job: GenerationJobSummary) {
  return job.updatedAt ?? job.finishedAt ?? job.startedAt ?? job.createdAt;
}

function normalizeGenerationProgress(progress: number | undefined) {
  return Math.min(100, Math.max(0, Math.round(progress ?? 0)));
}

function getMaterialAccessSummary(selectedMaterialCount: number) {
  if (selectedMaterialCount > 0) {
    return countLabel(selectedMaterialCount, "material linked", "materials linked");
  }

  return "No materials linked";
}

function getReferenceKnowledgeSummary(activeReferenceMaterialCount: number) {
  if (activeReferenceMaterialCount <= 0) {
    return null;
  }

  return countLabel(activeReferenceMaterialCount, "course library material cited", "course library materials cited");
}

function getDefaultDisplayCount(count: number | undefined) {
  return typeof count === "number" && count > 0 ? count : 0;
}

function formatGenerationJobSummary(
  job: Pick<GenerationJobSummary, "status" | "resultSummary">,
) {
  const summary = job.resultSummary?.trim();

  if (summary === "pending-ai-source-generation") {
    return "Preparing the lesson context for generation.";
  }

  if (summary === "waiting-for-source") {
    return "Waiting for materials before rendering.";
  }

  if (summary === "service-unreachable") {
    return "The AI or slide service could not be reached. Your setup is fine. Try again in a few minutes.";
  }

  if (summary === "ai-generate-source-failed") {
    return "The slide content could not be written. Try again. If it keeps failing, lower the page count or shorten the requirements.";
  }

  if (summary === "render-failed") {
    return "The slides could not be built. Try again.";
  }

  if (summary === "canceled-before-render-complete") {
    return "The task was canceled before this version finished.";
  }

  if (summary?.startsWith("ai-generating-source:")) {
    return "Generating the content draft.";
  }

  if (summary?.startsWith("rendering-from-source:")) {
    return "Source files are ready. Rendering has started.";
  }

  if (summary?.startsWith("default-artifact-delivered:")) {
    return "Outputs were created and are being saved.";
  }

  if (summary) {
    return summary;
  }

  if (job.status === "FAILED") {
    return "This generation failed. Try again.";
  }

  if (job.status === "CANCELED") {
    return "The task was canceled. You can generate again.";
  }

  if (job.status === "SUCCEEDED") {
    return "Generation finished. Open the preview or generate another version.";
  }

  return "The task is still running. Status refreshes automatically.";
}

function getSourceStatusLabel(status: string | null | undefined) {
  if (status === "PROCESSED") {
    return "Used for this version";
  }
  if (status === "PROCESSING") {
    return "In use";
  }
  if (status === "FAILED") {
    return "Could not be used";
  }
  return "Ready";
}

function getGenerationProgressFillClass(status: GenerationJobStatus) {
  if (status === "SUCCEEDED") {
    return "bg-gradient-to-r from-emerald-500 via-teal-500 to-cyan-500";
  }

  if (status === "FAILED" || status === "CANCELED") {
    return "bg-gradient-to-r from-rose-500 via-orange-500 to-amber-400";
  }

  if (status === "RUNNING") {
    return "bg-gradient-to-r from-blue-600 via-sky-500 to-teal-400";
  }

  return "bg-gradient-to-r from-amber-400 via-yellow-400 to-lime-400";
}

function GenerationProgressBar({
  job,
}: {
  job: Pick<GenerationJobSummary, "status" | "progress">;
}) {
  const progress = normalizeGenerationProgress(job.progress);

  return (
    <div className="h-2 overflow-hidden rounded-full bg-slate-200/70">
      <div
        className={`h-full rounded-full transition-[width] duration-700 ease-out ${getGenerationProgressFillClass(job.status)}`}
        style={{ width: `${progress}%` }}
      />
    </div>
  );
}

function getMaterialSummaryText(
  parsedMaterialCount: number,
  waitingMaterialCount: number,
  failedMaterialCount: number,
  activeReferenceMaterialCount: number,
  useDefaultSource: boolean,
) {
  const fragments = [
    countLabel(parsedMaterialCount, "material parsed", "materials parsed"),
    waitingMaterialCount > 0 ? `${waitingMaterialCount} parsing` : null,
    failedMaterialCount > 0 ? `${failedMaterialCount} failed` : null,
    !useDefaultSource && activeReferenceMaterialCount > 0
      ? countLabel(activeReferenceMaterialCount, "course library material cited", "course library materials cited")
      : null,
  ].filter(Boolean);

  return `${fragments.join(", ")}.`;
}

function buildCoursewareSections({
  chapterTitle,
  pageCount,
  teachingObjectives,
  keyPoints,
  difficultyPoints,
  includeExercises,
  includeInteractiveResources,
  includeAnimations,
}: {
  chapterTitle: string;
  pageCount: number;
  teachingObjectives: string[];
  keyPoints: string[];
  difficultyPoints: string[];
  includeExercises: boolean;
  includeInteractiveResources: boolean;
  includeAnimations: boolean;
}): WorkspacePreviewSection[] {
  const firstLine = (lines: string[], fallback: string) =>
    lines[0]?.replace(/[.;:。；：]+$/, "") || fallback;
  const objectiveText = firstLine(teachingObjectives, "what students should learn");
  const keyPoint = firstLine(keyPoints, "the core idea and method");
  const difficultyPoint = firstLine(difficultyPoints, "the hard part and common mistakes");
  const interactionText = includeInteractiveResources
    ? "Add questions students answer in class."
    : "Keep the pages static.";
  const motionText = includeAnimations
    ? "Use a light motion rhythm on key pages."
    : "Use a restrained static slide structure.";

  return [
    {
      title: `1. Cover and goals (pages 1-${Math.min(2, pageCount)})`,
      lines: [
        `The cover focuses on "${chapterTitle}".`,
        `Opening goal: ${objectiveText}.`,
        "The next page shows the path through the lesson.",
      ],
    },
    {
      title: "2. Core idea and example",
      lines: [
        `Build the main pages around ${keyPoint}.`,
        `Add a worked example for ${difficultyPoint}.`,
        motionText,
      ],
    },
    {
      title: "3. Practice",
      lines: [
        interactionText,
        includeExercises ? "Keep a practice page and a short feedback page." : "Use a question page instead of a full practice set.",
        "Keep each page focused. Skip decoration.",
      ],
    },
    {
      title: `4. Close and homework (last ${Math.min(2, pageCount)} pages)`,
      lines: [
        "Close by restating the key idea.",
        "The last page gives the homework and a short extension.",
        `Aim for about ${pageCount} pages.`,
      ],
    },
  ];
}

function buildStepItems() {
  return ["Create lesson", "Outline", "Slides", "Done"].map((label, index) => ({
    label,
    index,
    active: index === 2,
  }));
}

export function ProjectWorkspacePage() {
  const { projectId } = useParams();
  const queryClient = useQueryClient();
  const projectQuery = useProjectQuery(projectId);
  const readCourseOutline = Boolean(projectId) && !isDemoMode && !isApifoxMock;
  const courseOutlineQuery = useQuery({
    queryKey: semesterQueryKeys.lesson(projectId ?? ""),
    queryFn: ({ signal }) => getCourseLessonOutline(projectId ?? "", signal),
    enabled: readCourseOutline,
  });
  const courseLesson = courseOutlineQuery.data;
  const lessonCourseQuery = useQuery({
    queryKey: semesterQueryKeys.course(courseLesson?.courseId ?? ""),
    queryFn: () => getSemesterCourse(courseLesson?.courseId ?? ""),
    enabled: Boolean(courseLesson?.courseId),
  });
  const courseLibraryId = lessonCourseQuery.data?.libraryProjectId ?? undefined;
  const courseLibraryMaterialsQuery = useQuery({
    queryKey: queryKeys.materials(courseLibraryId ?? ""),
    queryFn: () => listProjectMaterials(courseLibraryId ?? "", { page: 1, pageSize: 100 }),
    enabled: Boolean(courseLibraryId),
  });
  const courseLibraryReadyCount =
    courseLibraryMaterialsQuery.data?.items.filter((item) => item.parseStatus === "PARSED").length ?? 0;
  const [includeCourseLibrary, setIncludeCourseLibrary] = useState(true);
  const searchesCourseLibrary = Boolean(courseLesson) && includeCourseLibrary && courseLibraryReadyCount > 0;
  const [outlineDraft, setOutlineDraft] = useState<{ projectId: string; revision: number; outline: LessonOutline }>();
  const currentOutlineDraft = outlineDraft?.projectId === projectId ? outlineDraft : undefined;
  const lessonOutline = currentOutlineDraft?.outline ?? courseLesson?.outline;
  const materialsQuery = useProjectMaterialsQuery(projectId);
  const generationJobsQuery = useProjectGenerationJobsQuery(projectId);
  const artifactsQuery = useProjectArtifactsQuery(projectId);
  const createGenerationJobMutation = useCreateGenerationJobMutation();
  const reportPreference = usePreferenceSignal();
  const generationBlocked = createGenerationJobMutation.isPending ||
    (readCourseOutline && (courseOutlineQuery.isPending || courseOutlineQuery.isError));
  const [lessonTitle, setLessonTitle] = useState("");
  const [subjectOverride, setSubjectOverride] = useState("");
  const [gradeOverride, setGradeOverride] = useState("");
  const [followUp, setFollowUp] = useState("");
  const [notes, setNotes] = useState<string[]>([]);
  const [clarification, setClarification] = useState<ClarifiedLesson | null>(null);
  const understandMutation = useUnderstandInstructionMutation();
  const [durationMinutes, setDurationMinutes] = useState(DEFAULT_DURATION_MINUTES);
  const [pageCount, setPageCount] = useState(DEFAULT_PAGE_COUNT);
  const pageCountSeededFor = useRef<string | null>(null);
  const [teachingObjectivesText, setTeachingObjectivesText] = useState("");
  const [keyPointsText, setKeyPointsText] = useState("");
  const [difficultyPointsText, setDifficultyPointsText] = useState("");
  const [includeExercises, setIncludeExercises] = useState(false);
  const includeInteractiveResources = false;
  const includeAnimations = false;
  const [includeReferenceKnowledge, setIncludeReferenceKnowledge] = useState(true);
  const [useDefaultSource, setUseDefaultSource] = useState(false);
  const [requirementDraft, setRequirementDraft] = useState("");
  const [draftSavedAt, setDraftSavedAt] = useState<string | null>(null);
  const [isDraftSaved, setIsDraftSaved] = useState(false);
  const [boundKnowledgeIds, setBoundKnowledgeIds] = useState<string[]>([]);
  const [selectedGenerationJobId, setSelectedGenerationJobId] = useState<string | undefined>();
  const referenceKnowledgeQueries = useQueries({
    queries: boundKnowledgeIds.map((knowledgeId) => ({
      queryKey: queryKeys.knowledgeBase(knowledgeId),
      queryFn: () => getKnowledgeBaseDetail(knowledgeId),
      enabled: Boolean(knowledgeId),
    })),
  });
  const project = projectQuery.data;

  useEffect(() => {
    if (!projectId) {
      return;
    }

    const savedDraft = readRequirementDraft(projectId);
    const initialDraft =
      savedDraft?.content ??
      projectQuery.data?.description ??
      "Goals:\nKey points:\nClass format:\nOutput:";
    const summary = buildRequirementSummary(initialDraft);
    const defaultTeachingObjectives = summary[0]?.[1] ?? "";
    const defaultKeyPoints = summary[1]?.[1] ?? "";

    setLessonTitle("");
    setSubjectOverride("");
    setGradeOverride("");
    setFollowUp("");
    setNotes([]);
    setClarification(null);
    setRequirementDraft(initialDraft);
    setDraftSavedAt(savedDraft?.updatedAt ?? null);
    setIsDraftSaved(Boolean(savedDraft));
    setTeachingObjectivesText(
      defaultTeachingObjectives.startsWith("Still needed") ? "" : defaultTeachingObjectives,
    );
    setKeyPointsText(defaultKeyPoints.startsWith("Still needed") ? "" : defaultKeyPoints);
    setDifficultyPointsText("");
    setDurationMinutes(readDurationMinutes(projectQuery.data?.description));
    if (pageCountSeededFor.current !== projectId) {
      setPageCount(DEFAULT_PAGE_COUNT);
    }
    setIncludeExercises(false);
    setIncludeReferenceKnowledge(true);
    setUseDefaultSource(false);
    setIncludeCourseLibrary(true);
    // Browser-only library bindings are demo data; real lessons use their course library instead.
    setBoundKnowledgeIds(isDemoMode || isApifoxMock ? getKnowledgeIdsBoundToProject(projectId) : []);
  }, [projectId, projectQuery.data?.description]);

  const materialItems = materialsQuery.data?.items ?? [];
  const parsedMaterials = materialItems.filter((item) => item.parseStatus === "PARSED");
  const waitingMaterialCount = materialItems.filter(
    (item) => item.parseStatus === "UPLOADED" || item.parseStatus === "PARSING",
  ).length;
  const failedMaterialCount = materialItems.filter((item) => item.parseStatus === "FAILED").length;
  const parsedMaterialIds = parsedMaterials.map((item) => item.id);
  const referenceKnowledgeBases = referenceKnowledgeQueries
    .map((query) => query.data)
    .filter((item): item is NonNullable<typeof item> => Boolean(item));
  const referenceKnowledgeLoading = referenceKnowledgeQueries.some((query) => query.isLoading);
  const referenceKnowledgeError = referenceKnowledgeQueries.find((query) => query.isError)?.error;
  const referenceMaterialIds = Array.from(
    new Set(
      referenceKnowledgeBases.flatMap((knowledgeBase) =>
        knowledgeBase.files
          .filter((file) => file.parseStatus === "PARSED")
          .filter((file) => !parsedMaterialIds.includes(file.id))
          .map((file) => file.id),
      ),
    ),
  );
  const selectedMaterialIds = useDefaultSource
    ? []
    : includeReferenceKnowledge
      ? Array.from(new Set([...parsedMaterialIds, ...referenceMaterialIds]))
      : parsedMaterialIds;
  const activeReferenceMaterialCount =
    useDefaultSource || !includeReferenceKnowledge ? 0 : referenceMaterialIds.length;
  const stepItems = buildStepItems();
  const latestOutputJobs =
    generationJobsQuery.data?.items.filter((item) => item.outputType === "COURSEWARE") ?? [];
  const recentOutputJobs = latestOutputJobs.slice(0, 4);
  const runningOutputJobCount = latestOutputJobs.filter((item) => item.status === "RUNNING").length;
  const failedOutputJobCount = latestOutputJobs.filter((item) => item.status === "FAILED").length;
  const succeededOutputJobCount = latestOutputJobs.filter(
    (item) => item.status === "SUCCEEDED",
  ).length;
  const latestOutputJob = latestOutputJobs[0] ?? null;
  const latestOutputJobDetailQuery = useGenerationJobQuery(latestOutputJob?.id);
  const startedJobId = createGenerationJobMutation.data?.id;
  const startedJobStatus =
    latestOutputJobs.find((item) => item.id === startedJobId)?.status ??
    createGenerationJobMutation.data?.status;
  // The "started" notice only while that job runs; its result shows on the right afterwards.
  const startedJobIsRunning =
    createGenerationJobMutation.isSuccess &&
    (startedJobStatus === "PENDING" || startedJobStatus === "RUNNING");
  const latestPageCount = latestOutputJobDetailQuery.data?.renderOptions?.pageCount;

  // Start from the page count of the last generation instead of the default.
  // Older course jobs saved one page per key point; that count was automatic, so it is not reused.
  const keyPointCount = courseOutlineQuery.data?.outline.slides.length ?? 0;
  const courseOutlinePending = readCourseOutline && courseOutlineQuery.isPending;
  useEffect(() => {
    if (!projectId || pageCountSeededFor.current === projectId || !latestOutputJobDetailQuery.data
      || courseOutlinePending) {
      return;
    }
    pageCountSeededFor.current = projectId;
    if (typeof latestPageCount === "number" && latestPageCount > keyPointCount) {
      setPageCount(latestPageCount);
    }
  }, [projectId, latestOutputJobDetailQuery.data, latestPageCount, keyPointCount, courseOutlinePending]);
  const generationJobDetailQuery = useGenerationJobQuery(selectedGenerationJobId);
  const generationJobSourcesQuery = useGenerationJobSourcesQuery(selectedGenerationJobId);
  const generationJobArtifactsQuery = useGenerationJobArtifactsQuery(selectedGenerationJobId);
  const latestOutputArtifacts = useMemo(
    () =>
      (artifactsQuery.data?.items ?? []).filter(
        (item) => item.artifactType.startsWith("COURSEWARE") && !isInternalArtifact(item.artifactType),
      ),
    [artifactsQuery.data?.items],
  );
  const latestArtifact = latestOutputArtifacts[0] ?? null;
  const exportedJobArtifacts = (generationJobArtifactsQuery.data?.items ?? []).filter(
    (item) => !isInternalArtifact(item.artifactType),
  );
  const teachingObjectiveLines = parseLineList(teachingObjectivesText);
  const keyPointLines = parseLineList(keyPointsText);
  const difficultyPointLines = parseLineList(difficultyPointsText);
  const activeGenerationOptions = [
    !lessonOutline && includeExercises ? "Include practice" : null,
    includeInteractiveResources ? "Include course library prompts" : null,
    includeAnimations ? "Use motion" : null,
    activeReferenceMaterialCount > 0
      ? `Include ${countLabel(activeReferenceMaterialCount, "course library material", "course library materials")}`
      : null,
  ].filter((item): item is string => Boolean(item));
  const generationOptionSummary = activeGenerationOptions.join(" · ");
  const previewSections = buildCoursewareSections({
    chapterTitle: lessonTitle || project?.chapterTitle || project?.name || "this lesson",
    pageCount,
    teachingObjectives: teachingObjectiveLines,
    keyPoints: keyPointLines,
    difficultyPoints: difficultyPointLines,
    includeExercises,
    includeInteractiveResources,
    includeAnimations,
  });

  useEffect(() => {
    if (!recentOutputJobs.length) {
      setSelectedGenerationJobId(undefined);
      return;
    }

    if (
      !selectedGenerationJobId ||
      !recentOutputJobs.some((job) => job.id === selectedGenerationJobId)
    ) {
      setSelectedGenerationJobId(recentOutputJobs[0]?.id);
    }
  }, [recentOutputJobs, selectedGenerationJobId]);

  if (projectQuery.isLoading) {
    return <LoadingBlock label="Loading workspace..." />;
  }

  if (projectQuery.isError || !project) {
    return (
      <FeedbackBlock
        description={getErrorMessage(projectQuery.error, "This lesson was not found, or its details failed to load")}
        title="Could not load the lesson"
        tone="error"
      />
    );
  }

  const currentProject = project;

  function handleCreateGenerationJob() {
    if (!projectId || generationBlocked) {
      return;
    }

    createGenerationJobMutation.mutate({
      projectId,
      title: `${lessonTitle || lessonOutline?.deckTitle || currentProject.name} Slides generation`,
      outputType: "COURSEWARE",
      lessonTitle: lessonTitle || lessonOutline?.deckTitle || currentProject.name,
      subject: subjectOverride || currentProject.subject,
      chapterTitle: currentProject.chapterTitle,
      gradeLevel: gradeOverride || currentProject.gradeLevel,
      durationMinutes,
      teachingObjectives: parseLineList(teachingObjectivesText),
      keyPoints: parseLineList(keyPointsText),
      difficultyPoints: parseLineList(difficultyPointsText),
      lessonOutline: lessonOutline ? {
        ...lessonOutline,
        slides: lessonOutline.slides.map((slide) => ({
          ...slide,
          points: slide.points.map((point) => point.trim()).filter(Boolean),
        })),
      } : undefined,
      lessonOutlineRevision: currentOutlineDraft?.revision ?? courseLesson?.revision,
      teacherRequirements: requirementNoteForGeneration(requirementDraft),
      pageCount,
      includeExercises,
      includeInteractiveResources,
      includeAnimations,
      includeReferenceMaterial: !useDefaultSource && activeReferenceMaterialCount > 0,
      includeCourseLibrary: courseLesson ? includeCourseLibrary : undefined,
      materialIds: selectedMaterialIds,
    }, {
      onSuccess: async () => {
        // The requirements note may show a lasting preference; checked in the background.
        reportPreference(projectId, requirementDraft, "generation");
        if (courseLesson) {
          const refreshed = await courseOutlineQuery.refetch();
          if (refreshed.isSuccess) {
            setOutlineDraft(undefined);
          }
          void queryClient.invalidateQueries({ queryKey: semesterQueryKeys.course(courseLesson.courseId) });
        }
      },
    });
  }

  function lessonFields(): LessonFieldSnapshot {
    if (clarification) {
      return {
        subject: clarification.subject,
        topic: clarification.topic,
        gradeLevel: clarification.gradeLevel,
        durationMinutes: clarification.durationMinutes,
        goals: clarification.goals,
      };
    }

    return {
      subject: subjectOverride || currentProject.subject,
      topic: lessonTitle || currentProject.chapterTitle || currentProject.name,
      gradeLevel: gradeOverride || currentProject.gradeLevel,
      durationMinutes,
      goals: teachingObjectivesText,
    };
  }

  async function handleClarify() {
    const instruction = followUp.trim();
    if (!instruction) {
      return;
    }

    const currentFields = lessonFields();
    const result = await understandMutation.mutateAsync({
      instruction,
      turns: notes,
      fields: currentFields,
    });
    setNotes((previous) => [...previous, instruction].slice(-6));
    setFollowUp("");
    setClarification(clarificationFromUnderstanding(result.structuredParams, currentFields));
  }

  function updateClarification(patch: Partial<LessonFieldSnapshot>) {
    setClarification((current) => (current ? { ...current, ...patch } : current));
  }

  function handleApplyClarification() {
    if (!clarification) {
      return;
    }

    if (clarification.topic) {
      setLessonTitle(clarification.topic);
    }
    if (clarification.subject) {
      setSubjectOverride(clarification.subject);
    }
    if (clarification.gradeLevel) {
      setGradeOverride(clarification.gradeLevel);
    }
    if (clarification.durationMinutes) {
      setDurationMinutes(clarification.durationMinutes);
    }
    if (clarification.goals) {
      setTeachingObjectivesText(clarification.goals);
    }
  }

  function handleSaveRequirementDraft() {
    if (!projectId) {
      return;
    }

    const savedDraft = saveRequirementDraft(projectId, requirementDraft);
    setDraftSavedAt(savedDraft?.updatedAt ?? null);
    setIsDraftSaved(true);
  }

  return (
    <PageScaffold density="compact" width="wide">
      {courseLesson ? (
        <nav aria-label="Course" className="mb-3 flex flex-wrap items-center gap-2 text-sm text-muted-foreground">
          <Link className="underline" to={`/courses/${courseLesson.courseId}`}>{courseLesson.courseName}</Link>
          <span aria-hidden="true">/</span>
          <span>Week {courseLesson.week} · {courseLesson.topic}</span>
        </nav>
      ) : null}
      <m.div
        className="overflow-hidden rounded-[10px] border border-border/70 bg-background"
        layout
        transition={ewMotionSpring}
      >
        <div className="border-b border-border bg-muted px-6 py-4">
          <StepIndicator items={stepItems} />
        </div>

        <div className="px-4 py-4 sm:px-5 sm:py-5 lg:px-6 lg:py-6">
          <m.div
            className="grid gap-5 xl:grid-cols-[360px_minmax(0,1fr)]"
            layout
            transition={ewMotionSpring}
          >
            <m.section
              className="ew-reveal space-y-[14px] rounded-[12px] border border-border bg-background p-5"
              layout
              transition={ewMotionSpring}
            >
              <div className="space-y-2">
                <h1 className="text-lg font-medium leading-7 text-foreground">
                  Slides setup
                </h1>

                {courseLesson ? null : <div className="ew-soft-block">
                  <p className="text-[13px] font-medium leading-[1.4] text-foreground/85">
                    Source outline
                  </p>
                  <p className="mt-2 text-[13px] leading-[1.5] text-muted-foreground">
                    {[
                      currentProject.subject,
                      currentProject.gradeLevel,
                      currentProject.chapterTitle,
                    ]
                      .filter(Boolean)
                      .join(" · ")}
                    {currentProject.description
                      ? `. ${currentProject.description}`
                      : ". This lesson is ready to generate."}
                  </p>
                </div>}
              </div>


              <div className="grid gap-2 sm:grid-cols-2">
                <label className="ew-metric-block">
                  <span className="block">Duration: {durationMinutes} min</span>
                  <Input
                    className="mt-2 h-8 border-transparent bg-muted/60 text-center"
                    min={1}
                    onChange={(event) => {
                      const nextValue = Number.parseInt(event.target.value, 10);
                      setDurationMinutes(Number.isNaN(nextValue) ? DEFAULT_DURATION_MINUTES : nextValue);
                    }}
                    type="number"
                    value={durationMinutes}
                  />
                </label>
                <label className="ew-metric-block">
                  <span className="block">
                    Pages: {pageCount}
                    {lessonOutline ? ` · from ${countLabel(lessonOutline.slides.length, "key point")}` : ""}
                  </span>
                  <Input
                    className="mt-2 h-8 border-transparent bg-muted/60 text-center"
                    min={1}
                    onChange={(event) => {
                      const nextValue = Number.parseInt(event.target.value, 10);
                      setPageCount(Number.isNaN(nextValue) ? DEFAULT_PAGE_COUNT : nextValue);
                    }}
                    type="number"
                    value={pageCount}
                  />
                </label>
              </div>

              <label className="block space-y-2">
                <span className="text-sm font-medium text-foreground">Generation title</span>
                <Input
                  onChange={(event) => setLessonTitle(event.target.value)}
                  placeholder={currentProject.name}
                  value={lessonTitle}
                />
              </label>

              <div className="ew-soft-block space-y-3">
                <span className="text-sm font-medium text-foreground">Clarify the lesson</span>
                {notes.length > 0 ? (
                  <ul className="space-y-1 text-[13px] leading-[1.5] text-muted-foreground">
                    {notes.map((note, index) => (
                      <li key={`${index}-${note}`}>{note}</li>
                    ))}
                  </ul>
                ) : null}
                <label className="block space-y-2">
                  <span className="sr-only">Lesson note</span>
                  <Textarea
                    className="min-h-24 bg-background"
                    onChange={(event) => setFollowUp(event.target.value)}
                    placeholder="Subject: Algorithms. Topic: Hash tables. Level: Year 2. Duration: 90 minutes. Goal: compare chaining and open addressing."
                    value={followUp}
                  />
                </label>
                <Button
                  disabled={understandMutation.isPending || followUp.trim().length === 0}
                  onClick={() => void handleClarify()}
                  size="sm"
                  type="button"
                  variant="outline"
                >
                  {understandMutation.isPending ? "Checking..." : "Check this note"}
                </Button>
                {understandMutation.isError ? (
                  <FeedbackBlock
                    description={getErrorMessage(understandMutation.error)}
                    title="Could not read that note"
                    tone="error"
                  />
                ) : null}
                {clarification ? (
                  <div className="space-y-2">
                    <div className="grid gap-2 sm:grid-cols-2">
                      <label className="block space-y-1">
                        <span className="text-sm font-medium text-foreground">Subject</span>
                        <Input
                          onChange={(event) => updateClarification({ subject: event.target.value })}
                          value={clarification.subject ?? ""}
                        />
                      </label>
                      <label className="block space-y-1">
                        <span className="text-sm font-medium text-foreground">Topic</span>
                        <Input
                          onChange={(event) => updateClarification({ topic: event.target.value })}
                          value={clarification.topic ?? ""}
                        />
                      </label>
                      <label className="block space-y-1">
                        <span className="text-sm font-medium text-foreground">Level</span>
                        <Input
                          onChange={(event) => updateClarification({ gradeLevel: event.target.value })}
                          value={clarification.gradeLevel ?? ""}
                        />
                      </label>
                      <label className="block space-y-1">
                        <span className="text-sm font-medium text-foreground">Duration</span>
                        <Input
                          min={1}
                          onChange={(event) => {
                            const nextValue = Number.parseInt(event.target.value, 10);
                            updateClarification({
                              durationMinutes:
                                Number.isFinite(nextValue) && nextValue > 0 ? nextValue : undefined,
                            });
                          }}
                          type="number"
                          value={clarification.durationMinutes ?? ""}
                        />
                      </label>
                    </div>
                    <label className="block space-y-1">
                      <span className="text-sm font-medium text-foreground">Goal</span>
                      <Textarea
                        className="min-h-[72px] bg-background"
                        onChange={(event) => updateClarification({ goals: event.target.value })}
                        value={clarification.goals ?? ""}
                      />
                    </label>
                    <p className="text-sm text-foreground/80">
                      {nextClarificationQuestion(clarification) ?? "These details are ready to apply."}
                    </p>
                    <Button onClick={handleApplyClarification} size="sm" type="button" variant="outline">
                      Use these details
                    </Button>
                  </div>
                ) : null}
              </div>

              <label className="block space-y-2">
                <span className="text-sm font-medium text-foreground">Requirements</span>
                <Textarea
                  className="min-h-24"
                  onChange={(event) => {
                    setRequirementDraft(event.target.value);
                    setIsDraftSaved(false);
                  }}
                  value={requirementDraft}
                />
              </label>

              <div className="ew-soft-block space-y-3">
                <label className="block space-y-2">
                  <span className="text-sm font-medium text-foreground">Teaching goals</span>
                  <Textarea
                    className="min-h-[88px] bg-background"
                    onChange={(event) => setTeachingObjectivesText(event.target.value)}
                    value={teachingObjectivesText}
                  />
                </label>

                <label className="block space-y-2">
                  <span className="text-sm font-medium text-foreground">Key points</span>
                  <Textarea
                    className="min-h-[88px] bg-background"
                    onChange={(event) => setKeyPointsText(event.target.value)}
                    value={keyPointsText}
                  />
                </label>

                <label className="block space-y-2">
                  <span className="text-sm font-medium text-foreground">Difficult points</span>
                  <Textarea
                    className="min-h-[88px] bg-background"
                    onChange={(event) => setDifficultyPointsText(event.target.value)}
                    value={difficultyPointsText}
                  />
                </label>
              </div>

              <div className="ew-soft-block space-y-2.5 text-sm text-foreground/80">
                {!lessonOutline ? <label className="flex items-center gap-3">
                  <Checkbox
                    checked={includeExercises}
                    onCheckedChange={(checked) => setIncludeExercises(checked === true)}
                  />
                  <span>Include practice automatically</span>
                </label> : null}
                {courseLesson && courseLibraryReadyCount > 0 ? (
                  <label className="flex items-center gap-3">
                    <Checkbox
                      checked={includeCourseLibrary}
                      onCheckedChange={(checked) => setIncludeCourseLibrary(checked === true)}
                    />
                    <span>
                      Search the course materials (
                      {countLabel(courseLibraryReadyCount, "file", "files")} of {courseLesson.courseName})
                    </span>
                  </label>
                ) : courseLesson && lessonCourseQuery.isSuccess && !courseLibraryMaterialsQuery.isLoading ? (
                  <p>
                    No course materials to search yet.{" "}
                    <Link className="underline" to={`/courses/${courseLesson.courseId}`}>
                      Add them on the course page
                    </Link>
                  </p>
                ) : null}
                {referenceMaterialIds.length > 0 ? (
                  <label className="flex items-center gap-3">
                    <Checkbox
                      checked={includeReferenceKnowledge}
                      disabled={useDefaultSource}
                      onCheckedChange={(checked) => setIncludeReferenceKnowledge(checked === true)}
                    />
                    <span>
                      Include{" "}
                      {countLabel(referenceMaterialIds.length, "course library material", "course library materials")}
                    </span>
                  </label>
                ) : null}
              </div>

              <div className="ew-soft-strip">
                {getMaterialSummaryText(
                  parsedMaterials.length,
                  waitingMaterialCount,
                  failedMaterialCount,
                  activeReferenceMaterialCount,
                  useDefaultSource,
                )}
              </div>

              {generationOptionSummary ? (
                <div className="ew-soft-strip">{generationOptionSummary}</div>
              ) : null}

              {referenceKnowledgeLoading ? <LoadingBlock label="Loading linked library entries..." /> : null}
              {referenceKnowledgeError ? (
                <FeedbackBlock
                  description={getErrorMessage(referenceKnowledgeError)}
                  title="Could not load library references"
                  tone="error"
                />
              ) : null}
              {!referenceKnowledgeLoading &&
              !referenceKnowledgeError &&
              referenceKnowledgeBases.length > 0 ? (
                <m.div
                  animate="show"
                  className="space-y-2"
                  initial="hidden"
                  variants={ewStaggerContainerVariants}
                >
                  {referenceKnowledgeBases.slice(0, 2).map((knowledgeBase) => (
                    <m.div
                      key={knowledgeBase.id}
                      className="rounded-[8px] bg-muted/55 px-3 py-2 text-sm text-foreground/80"
                      variants={ewStaggerItemVariants}
                    >
                      {knowledgeBase.title}
                    </m.div>
                  ))}
                </m.div>
              ) : null}

              {isDraftSaved && draftSavedAt ? (
                <div className="ew-soft-strip">Draft saved {formatChineseDate(draftSavedAt)}</div>
              ) : null}
              {courseOutlineQuery.isError ? (
                <FeedbackBlock
                  description={getErrorMessage(courseOutlineQuery.error)}
                  title="Could not check the lesson outline"
                  tone="error"
                  action={<Button onClick={() => void courseOutlineQuery.refetch()} size="sm" type="button">Retry</Button>}
                />
              ) : null}
              {createGenerationJobMutation.isError && !lessonOutline ? (
                <FeedbackBlock
                  description={getErrorMessage(createGenerationJobMutation.error)}
                  title="Could not start generation"
                  tone="error"
                />
              ) : null}
              {startedJobIsRunning ? (
                <FeedbackBlock
                  description="Generation started. Updates appear on the right, and you can open the preview from there."
                  title="Generation started"
                  tone="success"
                />
              ) : null}

              <div className="grid gap-2 sm:grid-cols-2">
                <Button
                  onClick={handleSaveRequirementDraft}
                  size="sm"
                  type="button"
                  variant="outline"
                >
                  Save draft
                </Button>
                <Button
                  className="w-full"
                  disabled={generationBlocked}
                  onClick={handleCreateGenerationJob}
                  size="sm"
                  type="button"
                  variant="brand"
                >
                  {createGenerationJobMutation.isPending ? "Generating..." : lessonOutline ? "Generate PPT" : "Generate"}
                </Button>
              </div>
              {currentProject ? <PublishToMoodle projectId={currentProject.id} /> : null}
            </m.section>

            <m.section
              className="ew-reveal flex min-h-[720px] flex-col rounded-[12px] border border-border bg-background p-5"
              layout
              transition={ewMotionSpring}
            >
              <div className="flex flex-wrap items-start justify-between gap-4">
                <div className="space-y-1">
                  <h2 className="text-lg font-medium leading-7 text-foreground">
                    Slides content
                  </h2>
                  <p className="text-sm leading-5 text-muted-foreground">
                    {currentProject.name} · Updated {formatChineseDate(currentProject.updatedAt)}
                  </p>
                </div>

                <div className="flex flex-wrap gap-2">
                  <Button asChild size="sm" variant="outline">
                    <Link to={`/projects/${currentProject.id}/materials`}>Materials</Link>
                  </Button>
                  <Button
                    disabled={generationBlocked}
                    onClick={handleCreateGenerationJob}
                    size="sm"
                    type="button"
                    variant="brand"
                  >
                    {createGenerationJobMutation.isPending ? "Generating..." : lessonOutline ? "Generate PPT" : "Generate again"}
                  </Button>
                </div>
              </div>

              {courseLesson && lessonOutline && projectId ? (
                <LessonOutlineEditor
                  disabled={generationBlocked}
                  onChange={(outline) => setOutlineDraft({
                    projectId, revision: currentOutlineDraft?.revision ?? courseLesson.revision, outline,
                  })}
                  onReset={currentOutlineDraft ? () => {
                    void courseOutlineQuery.refetch().then((refreshed) => {
                      if (refreshed.isSuccess) {
                        setOutlineDraft(undefined);
                        createGenerationJobMutation.reset();
                      }
                    });
                  } : undefined}
                  value={lessonOutline}
                />
              ) : null}
              {lessonOutline && createGenerationJobMutation.isError ? (
                <FeedbackBlock
                  description={getErrorMessage(createGenerationJobMutation.error)}
                  title="Could not generate from this outline"
                  tone="error"
                />
              ) : null}
              <m.div className="ew-soft-strip mt-4" layout transition={ewMotionSpring}>
                {[
                  `Target ${pageCount} pages`,
                  searchesCourseLibrary && selectedMaterialIds.length === 0
                    ? null
                    : getMaterialAccessSummary(selectedMaterialIds.length),
                  searchesCourseLibrary ? "Searches course materials" : null,
                  getReferenceKnowledgeSummary(activeReferenceMaterialCount),
                  lessonStatusLabel(currentProject.status),
                ]
                  .filter(Boolean)
                  .join(" · ")}
              </m.div>

              <m.div className="ew-soft-strip mt-3" layout transition={ewMotionSpring}>
                {latestOutputJob ? (
                  <div className="w-full space-y-2">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="text-sm font-medium text-foreground">
                          {latestOutputJob.title}
                        </span>
                        <StatusBadge
                          label={getGenerationJobLabel(latestOutputJob.status)}
                          tone={getGenerationJobTone(latestOutputJob.status)}
                        />
                      </div>
                      <span className="text-xs font-semibold text-foreground/70">
                        {normalizeGenerationProgress(latestOutputJob.progress)}%
                      </span>
                    </div>
                    <GenerationProgressBar job={latestOutputJob} />
                    <p className="text-xs leading-5 text-muted-foreground">
                      {formatGenerationJobSummary(latestOutputJob)}
                    </p>
                    {projectId && latestOutputJob.status !== "FAILED" && latestOutputJob.status !== "CANCELED" ? (
                      <SlideProgressPanel
                        jobId={latestOutputJob.id}
                        projectId={projectId}
                        running={latestOutputJob.status === "PENDING" || latestOutputJob.status === "RUNNING"}
                      />
                    ) : null}
                  </div>
                ) : (
                  "No slides generation yet."
                )}
              </m.div>

              <m.div className="ew-soft-strip mt-3" layout transition={ewMotionSpring}>
                {latestArtifact
                  ? `${latestArtifact.fileName} · V${latestArtifact.versionNo} · ${formatChineseDate(latestArtifact.createdAt)}`
                  : "No slides output yet."}
              </m.div>

              <m.div className="ew-soft-strip mt-3" layout transition={ewMotionSpring}>
                {[
                  `${latestOutputJobs.length} tasks`,
                  `${runningOutputJobCount} running`,
                  `${failedOutputJobCount} failed`,
                  `${succeededOutputJobCount} done`,
                ].join(" · ")}
              </m.div>

              {generationJobsQuery.isLoading ? (
                <div className="mt-4">
                  <LoadingBlock label="Syncing generation status..." />
                </div>
              ) : null}

              {!generationJobsQuery.isLoading && recentOutputJobs.length > 0 ? (
                <m.div
                  animate="show"
                  className="mt-4 space-y-3"
                  initial="hidden"
                  variants={ewStaggerContainerVariants}
                >
                  {recentOutputJobs.map((job) => (
                    <m.div
                      key={job.id}
                      className="ew-detail-panel"
                      layout
                      transition={ewMotionSpring}
                      variants={ewStaggerItemVariants}
                    >
                      <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
                        <div className="space-y-2">
                          <div className="flex flex-wrap items-center gap-2">
                            <p className="text-[15px] font-medium leading-[1.4] text-foreground">
                              {job.title}
                            </p>
                            <StatusBadge
                              label={getGenerationJobLabel(job.status)}
                              tone={getGenerationJobTone(job.status)}
                            />
                          </div>
                          <p className="text-[13px] leading-[1.6] text-foreground/80">
                            {[
                              `Progress ${normalizeGenerationProgress(job.progress)}%`,
                              `${job.artifactCount} outputs`,
                              `Updated ${formatChineseDate(getGenerationJobTimestamp(job))}`,
                            ].join(" · ")}
                          </p>
                          <GenerationProgressBar job={job} />
                          <p className="text-[13px] leading-[1.6] text-muted-foreground">
                            {formatGenerationJobSummary(job)}
                          </p>
                        </div>

                        <div className="flex flex-wrap gap-2">
                          <Button
                            onClick={() => setSelectedGenerationJobId(job.id)}
                            size="sm"
                            type="button"
                            variant={selectedGenerationJobId === job.id ? "brand" : "ghost"}
                          >
                            View details
                          </Button>
                          {job.status === "SUCCEEDED" && job.artifactCount > 0 ? (
                            <Button asChild size="sm" variant="outline">
                              <Link to={`/projects/${currentProject.id}/preview/ppt`}>
                                Open preview
                              </Link>
                            </Button>
                          ) : null}
                          <Button
                            disabled={createGenerationJobMutation.isPending}
                            onClick={handleCreateGenerationJob}
                            size="sm"
                            type="button"
                            variant={job.status === "FAILED" ? "brand" : "outline"}
                          >
                            {job.status === "FAILED" ? "Generate again" : "Generate another version"}
                          </Button>
                        </div>
                      </div>
                    </m.div>
                  ))}
                </m.div>
              ) : null}

              {selectedGenerationJobId ? (
                <m.div className="ew-detail-panel mt-4" layout transition={ewMotionSpring}>
                  <div className="flex flex-wrap items-center justify-between gap-3">
                    <div>
                      <p className="text-[15px] font-medium leading-[1.4] text-foreground">
                        Task details
                      </p>
                      <p className="mt-1 text-[13px] leading-[1.6] text-muted-foreground">
                        Loaded from the generation job, its sources, and its outputs.
                      </p>
                    </div>
                    {generationJobDetailQuery.data ? (
                      <StatusBadge
                        label={getGenerationJobLabel(generationJobDetailQuery.data.status)}
                        tone={getGenerationJobTone(generationJobDetailQuery.data.status)}
                      />
                    ) : null}
                  </div>

                  {generationJobDetailQuery.isLoading ? (
                    <div className="mt-3">
                      <LoadingBlock label="Loading task details..." />
                    </div>
                  ) : null}
                  {generationJobDetailQuery.isError ? (
                    <div className="mt-3">
                      <FeedbackBlock
                        description={getErrorMessage(generationJobDetailQuery.error)}
                        title="Could not load task details"
                        tone="error"
                      />
                    </div>
                  ) : null}

                  {generationJobDetailQuery.data ? (
                    <div className="mt-3 space-y-3">
                      <div className="grid gap-3 lg:grid-cols-2">
                        <div className="ew-soft-block">
                          <p className="text-[13px] font-medium leading-[1.4] text-foreground/85">
                            Content setup
                          </p>
                          <div className="mt-2 space-y-1.5 text-[13px] leading-[1.6] text-muted-foreground">
                            <p>
                              {[
                                generationJobDetailQuery.data.contentProfile?.subject,
                                generationJobDetailQuery.data.contentProfile?.gradeLevel,
                                generationJobDetailQuery.data.contentProfile?.lessonTitle,
                              ]
                                .filter(Boolean)
                                .join(" · ") || "No structured content setup was returned"}
                            </p>
                            <p>
                              Duration{" "}
                              {generationJobDetailQuery.data.contentProfile?.durationMinutes ??
                                durationMinutes}{" "}
                              min
                            </p>
                            {generationJobDetailQuery.data.contentProfile?.teachingObjectives
                              ?.length ? (
                              <p>
                                Goals:{" "}
                                {generationJobDetailQuery.data.contentProfile.teachingObjectives.join(
                                  "; ",
                                )}
                              </p>
                            ) : null}
                          </div>
                        </div>

                        <div className="ew-soft-block">
                          <p className="text-[13px] font-medium leading-[1.4] text-foreground/85">
                            Sources
                          </p>
                          <div className="mt-2 space-y-1.5 text-[13px] leading-[1.6] text-muted-foreground">
                            <p>
                              {[
                                countLabel(
                                  getDefaultDisplayCount(
                                    generationJobDetailQuery.data.selectionSummary?.materialCount,
                                  ),
                                  "material",
                                ),
                                countLabel(
                                  getDefaultDisplayCount(
                                    generationJobDetailQuery.data.selectionSummary?.totalSourceCount,
                                  ),
                                  "source",
                                ),
                                generationJobDetailQuery.data.selectionSummary?.warnings?.includes(
                                  "Course library passages were included.",
                                ) || generationJobDetailQuery.data.selectionSummary?.includeReferenceMaterial
                                  ? "Includes course materials"
                                  : generationJobDetailQuery.data.selectionSummary?.totalSourceCount
                                    ? "Lesson materials only"
                                    : "Written from the lesson outline",
                                ...(generationJobDetailQuery.data.contentProfile?.teacherPreferences?.length
                                  ? [
                                      countLabel(
                                        generationJobDetailQuery.data.contentProfile.teacherPreferences.length,
                                        "saved preference",
                                      ) + " applied",
                                    ]
                                  : []),
                              ].join(" · ")}
                            </p>
                            {generationJobDetailQuery.data.selectionSummary?.warnings?.length ? (
                              <p>
                                Notes:{" "}
                                {generationJobDetailQuery.data.selectionSummary.warnings.join("; ")}
                              </p>
                            ) : (
                              <p>No extra warnings were returned.</p>
                            )}
                          </div>
                        </div>
                      </div>

                      <div className="grid gap-3 lg:grid-cols-2">
                        <div className="ew-soft-block">
                          <p className="text-[13px] font-medium leading-[1.4] text-foreground/85">
                            Source files
                          </p>
                          {generationJobSourcesQuery.isLoading ? (
                            <p className="mt-2 text-[13px] leading-[1.6] text-muted-foreground">
                              Loading source files...
                            </p>
                          ) : generationJobSourcesQuery.data?.items.length ? (
                            <div className="mt-2 space-y-2">
                              {generationJobSourcesQuery.data.items.slice(0, 4).map((source) => (
                                <div key={source.id} className="ew-list-panel">
                                  <p className="text-[13px] font-medium leading-[1.5] text-foreground">
                                    {source.note ?? source.fileName}
                                  </p>
                                  <p className="mt-1 text-xs leading-[1.5] text-muted-foreground">
                                    {[
                                      source.sourceType === "COURSEWARE_DECK_JSON" ? "Slide content" : "Source file",
                                      getSourceStatusLabel(source.status),
                                    ].join(" · ")}
                                  </p>
                                </div>
                              ))}
                            </div>
                          ) : (
                            <p className="mt-2 text-[13px] leading-[1.6] text-muted-foreground">
                              This task has not returned a source file list.
                            </p>
                          )}
                        </div>

                        <div className="ew-soft-block">
                          <p className="text-[13px] font-medium leading-[1.4] text-foreground/85">
                            Outputs
                          </p>
                          {generationJobArtifactsQuery.isLoading ? (
                            <p className="mt-2 text-[13px] leading-[1.6] text-muted-foreground">
                              Loading outputs...
                            </p>
                          ) : exportedJobArtifacts.length ? (
                            <div className="mt-2 space-y-2">
                              {exportedJobArtifacts.map((artifact) => (
                                <div key={artifact.id} className="ew-list-panel">
                                  <p className="text-[13px] font-medium leading-[1.5] text-foreground">
                                    {artifact.fileName}
                                  </p>
                                  <p className="mt-1 text-xs leading-[1.5] text-muted-foreground">
                                    {[
                                      getArtifactTypeLabel(artifact.artifactType),
                                      `V${artifact.versionNo}`,
                                      formatChineseDate(artifact.createdAt),
                                    ].join(" · ")}
                                  </p>
                                </div>
                              ))}
                            </div>
                          ) : (
                            <p className="mt-2 text-[13px] leading-[1.6] text-muted-foreground">
                              This task has not returned any outputs yet.
                            </p>
                          )}
                        </div>
                      </div>
                    </div>
                  ) : null}
                </m.div>
              ) : null}

              {!generationJobsQuery.isLoading && recentOutputJobs.length === 0 ? (
                <div className="ew-soft-block mt-4 text-sm leading-6 text-muted-foreground">
                  No slides generation yet. Fill in the setup and generate the first version.
                </div>
              ) : null}

              {lessonOutline ? null : <div className="mt-5 flex-1">
                <AnimatePresence initial={false} mode="wait">
                  <m.div
                    key="slides"
                    animate="show"
                    className="space-y-3"
                    exit="exit"
                    initial="hidden"
                    variants={ewPanelVariants}
                  >
                    {previewSections.map((section) => (
                      <m.div
                        key={section.title}
                        className="ew-detail-panel"
                        layout
                        transition={ewMotionSpring}
                      >
                        <p className="text-[15px] font-medium leading-[1.4] text-foreground">
                          {section.title}
                        </p>
                        <div className="mt-2 space-y-1.5">
                          {section.lines.map((line, index) => (
                            <p
                              key={`${section.title}-${index}`}
                              className="text-[13px] leading-[1.6] text-foreground/85"
                            >
                              {line}
                            </p>
                          ))}
                        </div>
                      </m.div>
                    ))}
                  </m.div>
                </AnimatePresence>
              </div>}

              {generationJobsQuery.isError ? (
                <div className="mt-4">
                  <FeedbackBlock
                    description={getErrorMessage(generationJobsQuery.error)}
                    title="Could not load tasks"
                    tone="error"
                  />
                </div>
              ) : null}

              <div className="mt-5 flex flex-wrap items-center justify-between gap-3">
                <p className="text-xs leading-[1.4] text-muted-foreground">
                  You can change the page count and generate again.
                </p>

                <div className="flex flex-wrap gap-2">
                  <Button asChild size="sm" variant="outline">
                    <Link to={`/projects/${currentProject.id}/versions`}>Versions</Link>
                  </Button>
                  <Button asChild size="sm" type="button">
                    <Link to={`/projects/${currentProject.id}/preview/ppt`}>
                      Open slides preview
                    </Link>
                  </Button>
                </div>
              </div>
            </m.section>
          </m.div>
        </div>
      </m.div>
    </PageScaffold>
  );
}
