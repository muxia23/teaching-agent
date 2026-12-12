import type {
  GenerationExportFormat,
  GenerationJobCreateInput,
  GenerationOutputType,
  GenerationSourceSelection,
} from "@/services/api/types";

export function parseLineList(value: string) {
  return value
    .split(/\n|,|，|;|；/)
    .map((item) => item.trim())
    .filter(Boolean);
}

function normalizeString(value: string | undefined) {
  const normalizedValue = value?.trim();
  return normalizedValue ? normalizedValue : undefined;
}

function buildRenderOptions(input: GenerationJobCreateInput) {
  const themeName = normalizeString(input.themeName) ?? "stage2";

  if (input.outputType === "COURSEWARE") {
    return {
      themeName,
      pageCount: input.pageCount,
      includeCover: input.includeCover,
      includeAgenda: input.includeAgenda,
      includeSummary: input.includeSummary,
      includeExercises: input.includeExercises,
      includeInteractiveResources: input.includeInteractiveResources,
      includeAnimations: input.includeAnimations,
      exportFormats: input.exportFormats,
    };
  }

  return {
    themeName,
    includeExercises: input.includeExercises,
    includeInteractiveResources: input.includeInteractiveResources,
    includeAnimations: input.includeAnimations,
    exportFormats: input.exportFormats,
  };
}

function buildSourceSelection(input: GenerationJobCreateInput): GenerationSourceSelection {
  const materialIds = Array.from(new Set((input.materialIds ?? []).filter(Boolean)));

  if (materialIds.length === 0) {
    return input.includeCourseLibrary === false
      ? { mode: "AI_AUTO", includeCourseLibrary: false }
      : { mode: "AI_AUTO" };
  }

  const selection: GenerationSourceSelection = {
    materialIds,
  };
  const retrievalKeyword = normalizeString(input.lessonTitle)
    || normalizeString(input.chapterTitle)
    || normalizeString(input.subject);

  if (retrievalKeyword) {
    selection.keyword = retrievalKeyword.slice(0, 80);
  }

  if (input.includeReferenceMaterial) {
    selection.includeReferenceMaterial = true;
  }

  if (input.includeCourseLibrary === false) {
    selection.includeCourseLibrary = false;
  }

  if (input.citationMode) {
    selection.citationMode = input.citationMode;
  }

  if (input.outputType === "GAME" || input.outputType === "ANIMATION") {
    selection.mode = "AI_AUTO";
  }

  return selection;
}

export function getDefaultExportFormats(
  outputType: GenerationOutputType,
): GenerationExportFormat[] {
  return outputType === "COURSEWARE" ? ["PDF", "HTML"] : ["DOCX", "HTML"];
}

export function buildGenerationJobRequest(input: GenerationJobCreateInput) {
  const language = normalizeString(input.language) ?? "en";

  return {
    title: input.title.trim(),
    outputType: input.outputType,
    contentProfile: {
      lessonTitle: input.lessonTitle.trim(),
      subject: input.subject.trim(),
      chapterTitle: normalizeString(input.chapterTitle),
      gradeLevel: normalizeString(input.gradeLevel),
      audience: normalizeString(input.audience),
      durationMinutes: input.durationMinutes,
      language,
      teachingObjectives: input.teachingObjectives?.length ? input.teachingObjectives : undefined,
      keyPoints: input.keyPoints?.length ? input.keyPoints : undefined,
      difficultyPoints: input.difficultyPoints?.length ? input.difficultyPoints : undefined,
      teacherRequirements: normalizeString(input.teacherRequirements),
      ...(input.lessonOutline && {
        lessonOutline: input.lessonOutline,
        lessonOutlineRevision: input.lessonOutlineRevision,
      }),
    },
    sourceSelection: buildSourceSelection(input),
    renderOptions: buildRenderOptions(input),
  };
}
