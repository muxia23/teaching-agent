import { describe, expect, it } from "@voidzero-dev/vite-plus-test";

import {
  buildGenerationJobRequest,
  getDefaultExportFormats,
  parseLineList,
} from "@/services/api/generation-request";

function expectJsonEqual(actual: unknown, expected: unknown) {
  expect(JSON.stringify(actual)).toBe(JSON.stringify(expected));
}

describe("generation request helpers", () => {
  it("builds a material-driven courseware request", () => {
    const request = buildGenerationJobRequest({
      projectId: "project-1",
      title: " Binary search trees slides ",
      outputType: "COURSEWARE",
      lessonTitle: " Binary search trees ",
      subject: "Data structures",
      chapterTitle: " Search trees ",
      gradeLevel: "Year 2",
      durationMinutes: 45,
      teachingObjectives: [" Compare search paths ", "Understand tree shape"],
      keyPoints: ["Insertion", " Deletion "],
      difficultyPoints: [" Deletion order "],
      materialIds: ["mat-1", "mat-2", "mat-1"],
      includeReferenceMaterial: true,
      includeExercises: true,
      includeInteractiveResources: true,
      pageCount: 12,
      exportFormats: ["PDF", "HTML"],
    });

    expectJsonEqual(
      {
        title: request.title,
        outputType: request.outputType,
        contentProfile: request.contentProfile,
      },
      {
      title: "Binary search trees slides",
      outputType: "COURSEWARE",
      contentProfile: {
        lessonTitle: "Binary search trees",
        subject: "Data structures",
        chapterTitle: "Search trees",
        gradeLevel: "Year 2",
        durationMinutes: 45,
        language: "en",
        teachingObjectives: [" Compare search paths ", "Understand tree shape"],
        keyPoints: ["Insertion", " Deletion "],
        difficultyPoints: [" Deletion order "],
      },
      },
    );

    expectJsonEqual(request.sourceSelection, {
      materialIds: ["mat-1", "mat-2"],
      keyword: "Binary search trees",
      includeReferenceMaterial: true,
    });
    expectJsonEqual(request.renderOptions, {
      themeName: "stage2",
      pageCount: 12,
      includeCover: undefined,
      includeAgenda: undefined,
      includeSummary: undefined,
      includeExercises: true,
      includeInteractiveResources: true,
      includeAnimations: undefined,
      exportFormats: ["PDF", "HTML"],
    });
  });

  it("generates from the lesson profile when no materials are selected", () => {
    const request = buildGenerationJobRequest({
      projectId: "project-1",
      title: " Game ",
      outputType: "GAME",
      lessonTitle: "Sample",
      subject: "Data structures",
      materialIds: [],
      includeExercises: true,
    });

    expectJsonEqual(request.sourceSelection, {
      mode: "AI_AUTO",
    });
    expectJsonEqual(request.renderOptions, {
      themeName: "stage2",
      includeExercises: true,
      includeInteractiveResources: undefined,
      includeAnimations: undefined,
      exportFormats: undefined,
    });
  });

  it("tells the backend when a course lesson should skip the course library", () => {
    const base = {
      projectId: "project-1",
      title: "Week 1 slides",
      outputType: "COURSEWARE" as const,
      lessonTitle: "Binary search trees",
      subject: "Data structures",
    };

    expectJsonEqual(
      buildGenerationJobRequest({ ...base, materialIds: [], includeCourseLibrary: false }).sourceSelection,
      { mode: "AI_AUTO", includeCourseLibrary: false },
    );
    expect(
      buildGenerationJobRequest({ ...base, materialIds: ["m1"], includeCourseLibrary: false }).sourceSelection
        .includeCourseLibrary,
    ).toBe(false);
    expectJsonEqual(
      buildGenerationJobRequest({ ...base, materialIds: [], includeCourseLibrary: true }).sourceSelection,
      { mode: "AI_AUTO" },
    );
  });

  it("uses AI_AUTO mode for game and animation requests backed by materials", () => {
    expectJsonEqual(
      buildGenerationJobRequest({
        projectId: "project-1",
        title: " Game ",
        outputType: "GAME",
        lessonTitle: "Sample",
        subject: "Data structures",
        materialIds: ["mat-1"],
      }).sourceSelection,
      {
        materialIds: ["mat-1"],
        keyword: "Sample",
        mode: "AI_AUTO",
      },
    );

    expectJsonEqual(
      buildGenerationJobRequest({
        projectId: "project-1",
        title: " Animation ",
        outputType: "ANIMATION",
        lessonTitle: "Sample",
        subject: "Data structures",
        materialIds: ["mat-2"],
        includeReferenceMaterial: true,
        citationMode: "APPENDIX",
      }).sourceSelection,
      {
        materialIds: ["mat-2"],
        keyword: "Sample",
        includeReferenceMaterial: true,
        citationMode: "APPENDIX",
        mode: "AI_AUTO",
      },
    );
  });

  it("parses freeform lines and commas into structured lists", () => {
    expectJsonEqual(parseLineList("Goal one\nGoal two，Goal three; Goal four；Goal five"), [
      "Goal one",
      "Goal two",
      "Goal three",
      "Goal four",
      "Goal five",
    ]);
    expectJsonEqual(getDefaultExportFormats("GAME"), ["DOCX", "HTML"]);
  });
  it("sends the teacher's request note with the lesson profile", () => {
    const base = {
      projectId: "project-1",
      title: "Week 9 slides",
      outputType: "COURSEWARE" as const,
      lessonTitle: "Hash tables",
      subject: "Data structures",
      materialIds: [],
    };

    expect(
      buildGenerationJobRequest({ ...base, teacherRequirements: "  Keep each slide to at most four bullets.  " })
        .contentProfile.teacherRequirements,
    ).toBe("Keep each slide to at most four bullets.");
    expect(
      buildGenerationJobRequest({ ...base, teacherRequirements: "   " }).contentProfile.teacherRequirements,
    ).toBeUndefined();
  });
});
