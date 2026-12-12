import {
  clearStoredSession,
  getStoredSession,
  setStoredSession,
  toUserProfile,
} from "@/features/auth/auth-storage";
import type {
  AccessLink,
  ArtifactDetail,
  ArtifactSummary,
  FragmentDetail,
  FragmentSearchParams,
  FragmentSummary,
  GenerationJobCreateInput,
  GenerationJobDetail,
  GenerationJobSummary,
  GenerationSourceSummary,
  MaterialCreateInput,
  MaterialDetail,
  ParseJobCreateInput,
  ParseJobDetail,
  ParseJobSummary,
  ParseJobUpdateInput,
  Project,
  ProjectCreateInput,
  ProjectUpdateInput,
  SessionTokenData,
  UserProfile,
} from "@/services/api/types";

const DEMO_PROJECTS_KEY = "eduweave.demo.projects";
const DEMO_MATERIALS_KEY = "eduweave.demo.materials";
const DEMO_PARSE_JOBS_KEY = "eduweave.demo.parse-jobs";
const DEMO_GENERATION_JOBS_KEY = "eduweave.demo.generation-jobs";
const DEMO_ARTIFACTS_KEY = "eduweave.demo.artifacts";
const DEMO_INSUFFICIENT_BALANCE_MESSAGE =
  "Not enough balance to start a new generation task. Existing generation records can still be viewed and previewed.";

const demoUser = {
  id: "usr_teacher01",
  name: "Alex Chen",
};

const seededProjects: Project[] = [
  {
    id: "project-history-001",
    name: "Binary search trees",
    subject: "Data structures",
    gradeLevel: "Year 2",
    semester: "Spring",
    chapterTitle: "Search trees",
    description:
      "Build a lesson on binary search tree insertion, search, and deletion, with slides.",
    status: "ACTIVE",
    tags: ["data structures", "trees"],
    ownerUserId: demoUser.id,
    owner: demoUser,
    visibility: "PRIVATE",
    accessLevel: "OWNER",
    metrics: {
      materialCount: 6,
      parsedMaterialCount: 5,
      fragmentCount: 18,
      parseJobCount: 2,
      generationJobCount: 3,
      artifactCount: 6,
      interactiveResourceCount: 1,
    },
    createdAt: "2026-03-02T08:00:00Z",
    updatedAt: "2026-03-07T08:00:00Z",
  },
  {
    id: "project-math-002",
    name: "AVL trees",
    subject: "Data structures",
    gradeLevel: "Year 2",
    semester: "Spring",
    chapterTitle: "Balanced trees",
    description: "Explain AVL rotations with worked examples.",
    status: "DRAFT",
    tags: ["data structures", "trees"],
    ownerUserId: demoUser.id,
    owner: demoUser,
    visibility: "PRIVATE",
    accessLevel: "OWNER",
    metrics: {
      materialCount: 12,
      parsedMaterialCount: 12,
      fragmentCount: 26,
      parseJobCount: 3,
      generationJobCount: 1,
      artifactCount: 2,
      interactiveResourceCount: 0,
    },
    createdAt: "2026-03-01T08:00:00Z",
    updatedAt: "2026-03-05T08:00:00Z",
  },
  {
    id: "project-biology-003",
    name: "Hash tables",
    subject: "Data structures",
    gradeLevel: "Year 2",
    semester: "Autumn",
    chapterTitle: "Hashing",
    description: "Teach collision strategies with diagrams.",
    status: "ACTIVE",
    tags: ["data structures", "hashing"],
    ownerUserId: demoUser.id,
    owner: demoUser,
    visibility: "PRIVATE",
    accessLevel: "OWNER",
    metrics: {
      materialCount: 9,
      parsedMaterialCount: 8,
      fragmentCount: 20,
      parseJobCount: 2,
      generationJobCount: 2,
      artifactCount: 6,
      interactiveResourceCount: 1,
    },
    createdAt: "2026-02-27T08:00:00Z",
    updatedAt: "2026-03-03T08:00:00Z",
  },
];

const demoMaterials: Record<string, MaterialDetail[]> = {
  "project-history-001": [
    {
      id: "mat-history-1",
      projectId: "project-history-001",
      title: "Textbook notes and figures",
      originalFileName: "history-textbook.pdf",
      fileType: "PDF",
      mimeType: "application/pdf",
      fileSize: 5621000,
      parseStatus: "PARSED",
      storageProvider: "demo",
      storageKey: "materials/history-textbook.pdf",
      versionLabel: "v1.0",
      tags: ["textbook", "core"],
      createdAt: "2026-03-03T08:00:00Z",
      updatedAt: "2026-03-03T09:00:00Z",
      description: "Textbook notes and figures for binary search trees.",
      latestParsedAt: "2026-03-03T09:00:00Z",
      technicalMeta: { pageCount: 24, detectedLanguage: "en" },
    },
    {
      id: "mat-history-2",
      projectId: "project-history-001",
      title: "Worked example video",
      originalFileName: "history-case.mp4",
      fileType: "VIDEO",
      mimeType: "video/mp4",
      fileSize: 34220000,
      parseStatus: "PARSING",
      storageProvider: "demo",
      storageKey: "materials/history-case.mp4",
      createdAt: "2026-03-04T08:00:00Z",
      updatedAt: "2026-03-04T08:30:00Z",
      technicalMeta: { durationSeconds: 215 },
    },
    {
      id: "mat-history-3",
      projectId: "project-history-001",
      title: "Reference lesson plan",
      originalFileName: "lesson-plan.docx",
      fileType: "DOCX",
      mimeType: "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
      fileSize: 860000,
      parseStatus: "PARSED",
      storageProvider: "demo",
      storageKey: "materials/lesson-plan.docx",
      createdAt: "2026-03-04T10:00:00Z",
      updatedAt: "2026-03-04T10:10:00Z",
      technicalMeta: { detectedLanguage: "en" },
    },
  ],
  "project-math-002": [
    {
      id: "mat-math-1",
      projectId: "project-math-002",
      title: "AVL tree notes",
      originalFileName: "geometry-summary.pdf",
      fileType: "PDF",
      mimeType: "application/pdf",
      fileSize: 3420000,
      parseStatus: "PARSED",
      storageProvider: "demo",
      storageKey: "materials/geometry-summary.pdf",
      createdAt: "2026-03-01T08:00:00Z",
      updatedAt: "2026-03-01T08:20:00Z",
      technicalMeta: { pageCount: 18 },
    },
  ],
  "project-biology-003": [
    {
      id: "mat-biology-1",
      projectId: "project-biology-003",
      title: "Hash table diagrams",
      originalFileName: "cell-images.pptx",
      fileType: "PPTX",
      mimeType: "application/vnd.openxmlformats-officedocument.presentationml.presentation",
      fileSize: 6120000,
      parseStatus: "PARSED",
      storageProvider: "demo",
      storageKey: "materials/cell-images.pptx",
      createdAt: "2026-02-28T08:00:00Z",
      updatedAt: "2026-02-28T08:30:00Z",
      technicalMeta: { slideCount: 16 },
    },
  ],
};

function createDemoArtifacts(input: {
  projectId: string;
  generationJobId: string;
  versionNo: number;
  lessonTitle: string;
  outputType: GenerationJobCreateInput["outputType"];
  createdAt: string;
}): ArtifactSummary[] {
  const fileBaseName = getDemoArtifactBaseName(input.lessonTitle, input.outputType);

  if (input.outputType === "COURSEWARE") {
    return [
      {
        id: `${input.generationJobId}-pptx`,
        projectId: input.projectId,
        generationJobId: input.generationJobId,
        artifactType: "COURSEWARE_PPTX",
        fileName: `${fileBaseName}.pptx`,
        mimeType: "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        fileSize: 1_860_000,
        versionNo: input.versionNo,
        storageProvider: "demo",
        storageKey: `artifacts/${input.projectId}/${input.generationJobId}/courseware.pptx`,
        createdAt: input.createdAt,
      },
      {
        id: `${input.generationJobId}-pdf`,
        projectId: input.projectId,
        generationJobId: input.generationJobId,
        artifactType: "COURSEWARE_PDF",
        fileName: `${fileBaseName}.pdf`,
        mimeType: "application/pdf",
        fileSize: 1_240_000,
        versionNo: input.versionNo,
        storageProvider: "demo",
        storageKey: `artifacts/${input.projectId}/${input.generationJobId}/courseware.pdf`,
        createdAt: input.createdAt,
      },
      {
        id: `${input.generationJobId}-html`,
        projectId: input.projectId,
        generationJobId: input.generationJobId,
        artifactType: "COURSEWARE_HTML",
        fileName: `${fileBaseName}.html`,
        mimeType: "text/html",
        fileSize: 260_000,
        versionNo: input.versionNo,
        storageProvider: "demo",
        storageKey: `artifacts/${input.projectId}/${input.generationJobId}/courseware.html`,
        createdAt: input.createdAt,
      },
    ];
  }

  if (input.outputType === "GAME") {
    return [
      {
        id: `${input.generationJobId}-html`,
        projectId: input.projectId,
        generationJobId: input.generationJobId,
        artifactType: "GAME_HTML",
        fileName: `${fileBaseName}.html`,
        mimeType: "text/html",
        fileSize: 240_000,
        versionNo: input.versionNo,
        storageProvider: "demo",
        storageKey: `artifacts/${input.projectId}/${input.generationJobId}/game.html`,
        createdAt: input.createdAt,
      },
    ];
  }

  return [
    {
      id: `${input.generationJobId}-html`,
      projectId: input.projectId,
      generationJobId: input.generationJobId,
      artifactType: "ANIMATION_HTML",
      fileName: `${fileBaseName}.html`,
      mimeType: "text/html",
      fileSize: 210_000,
      versionNo: input.versionNo,
      storageProvider: "demo",
      storageKey: `artifacts/${input.projectId}/${input.generationJobId}/animation.html`,
      createdAt: input.createdAt,
    },
  ];
}

function getDemoArtifactBaseName(
  lessonTitle: string,
  outputType: GenerationJobCreateInput["outputType"],
) {
  const normalizedTitle = lessonTitle.trim();

  if (outputType === "COURSEWARE" || outputType === "SLIDE_DECK") {
    return normalizedTitle.endsWith(" slides") ? normalizedTitle : `${normalizedTitle} slides`;
  }

  if (outputType === "GAME") {
    return normalizedTitle.endsWith(" game") ? normalizedTitle : `${normalizedTitle} game`;
  }

  return normalizedTitle.endsWith(" animation") ? normalizedTitle : `${normalizedTitle} animation`;
}

type DemoGenerationJob = GenerationJobDetail & {
  demoArtifactVersionNo?: number;
};

const demoGenerationDurationsMs = {
  COURSEWARE: 12_000,
  SLIDE_DECK: 12_000,
  GAME: 8_000,
  ANIMATION: 8_000,
} satisfies Record<GenerationJobCreateInput["outputType"], number>;

const demoRunningProgressFloor = 6;
const demoRunningProgressCeiling = 96;

function getDemoOutputLabel(outputType: GenerationJobCreateInput["outputType"]) {
  if (outputType === "COURSEWARE" || outputType === "SLIDE_DECK") {
    return "Slides";
  }

  if (outputType === "GAME") {
    return "Game";
  }

  return "Animation";
}

function getDemoGenerationRunningSummary(
  outputType: GenerationJobCreateInput["outputType"],
  progress: number,
) {
  const outputLabel = getDemoOutputLabel(outputType);

  if (progress < 25) {
    return `Demo mode: preparing the default ${outputLabel}`;
  }

  if (progress < 55) {
    return `Demo mode: drafting ${outputLabel} content`;
  }

  if (progress < 85) {
    return `Demo mode: arranging the ${outputLabel} structure`;
  }

  return `Demo mode: exporting the default ${outputLabel} file`;
}

function buildDemoGenerationProgress(
  job: Pick<DemoGenerationJob, "createdAt" | "outputType" | "progress">,
  nowMs: number,
) {
  const createdAtMs = Date.parse(job.createdAt);

  if (Number.isNaN(createdAtMs)) {
    return demoRunningProgressCeiling;
  }

  const durationMs = demoGenerationDurationsMs[job.outputType];
  const elapsedMs = Math.max(0, nowMs - createdAtMs);
  const ratio = Math.min(elapsedMs / durationMs, 1);
  const computedProgress = Math.round(
    demoRunningProgressFloor +
      ratio * (demoRunningProgressCeiling - demoRunningProgressFloor),
  );

  return Math.max(job.progress ?? 0, computedProgress);
}

function advanceDemoGenerationState() {
  const generationJobs = readGenerationJobs();
  const artifacts = readArtifacts();
  const nowMs = Date.now();
  const touchedProjectIds = new Set<string>();
  let jobsChanged = false;
  let artifactsChanged = false;

  const nextGenerationJobs = Object.fromEntries(
    Object.entries(generationJobs).map(([projectId, jobs]) => [
      projectId,
      jobs.map((rawJob) => {
        const job = rawJob as DemoGenerationJob;

        if (
          typeof job.demoArtifactVersionNo !== "number" ||
          (job.status !== "PENDING" && job.status !== "RUNNING") ||
          typeof job.finishedAt === "string"
        ) {
          return rawJob;
        }

        const progress = buildDemoGenerationProgress(job, nowMs);
        const isFinished = progress >= 100 || nowMs - Date.parse(job.createdAt) >= demoGenerationDurationsMs[job.outputType];

        if (!isFinished) {
          const nextJob: DemoGenerationJob = {
            ...job,
            status: "RUNNING",
            progress,
            artifactCount: 0,
            startedAt: job.startedAt ?? job.createdAt,
            updatedAt: new Date(nowMs).toISOString(),
            resultSummary: getDemoGenerationRunningSummary(job.outputType, progress),
          };

          jobsChanged = true;
          touchedProjectIds.add(projectId);
          return nextJob;
        }

        const existingArtifacts = (artifacts[projectId] ?? []).filter(
          (artifact) => artifact.generationJobId === job.id,
        );
        const finishedAt = new Date(nowMs).toISOString();
        let finalizedArtifacts = existingArtifacts;

        if (finalizedArtifacts.length === 0) {
          finalizedArtifacts = createDemoArtifacts({
            projectId,
            generationJobId: job.id,
            versionNo:
              job.demoArtifactVersionNo ??
              Math.max(0, ...(artifacts[projectId] ?? []).map((artifact) => artifact.versionNo)) +
                1,
            lessonTitle: job.contentProfile?.lessonTitle ?? job.title,
            outputType: job.outputType,
            createdAt: finishedAt,
          });
          artifacts[projectId] = [...finalizedArtifacts, ...(artifacts[projectId] ?? [])];
          artifactsChanged = true;
        }

        jobsChanged = true;
        touchedProjectIds.add(projectId);

        return {
          ...job,
          status: "SUCCEEDED",
          progress: 100,
          artifactCount: finalizedArtifacts.length,
          updatedAt: finishedAt,
          finishedAt,
          resultSummary: `Demo mode finished the default ${getDemoOutputLabel(job.outputType)} generation`,
        } satisfies DemoGenerationJob;
      }),
    ]),
  ) as Record<string, GenerationJobDetail[]>;

  if (jobsChanged) {
    saveGenerationJobs(nextGenerationJobs);
  }

  if (artifactsChanged) {
    saveArtifacts(artifacts);
  }

  if (artifactsChanged) {
    touchedProjectIds.forEach((projectId) => {
      syncProjectMetrics(projectId);
    });
  }

  return {
    generationJobs: jobsChanged ? nextGenerationJobs : generationJobs,
    artifacts,
  };
}

const demoGenerationJobs: Record<string, GenerationJobDetail[]> = {
  "project-history-001": [
    {
      id: "job-history-0",
      projectId: "project-history-001",
      title: "Binary search trees slides v1",
      outputType: "COURSEWARE",
      jobType: "SLIDE_DECK",
      status: "SUCCEEDED",
      progress: 100,
      artifactCount: 3,
      resultSummary: "Finished the first slides export",
      createdAt: "2026-03-05T06:00:00Z",
      updatedAt: "2026-03-05T06:30:00Z",
      finishedAt: "2026-03-05T06:30:00Z",
    },
    {
      id: "job-history-1",
      projectId: "project-history-001",
      title: "Binary search trees slides",
      outputType: "COURSEWARE",
      jobType: "SLIDE_DECK",
      status: "SUCCEEDED",
      progress: 100,
      artifactCount: 3,
      resultSummary: "Slides v2 is ready to preview and export",
      createdAt: "2026-03-07T06:00:00Z",
      updatedAt: "2026-03-07T06:20:00Z",
      finishedAt: "2026-03-07T06:20:00Z",
    },
    {
      id: "job-history-2",
      projectId: "project-history-001",
      title: "Binary search trees slides v3",
      outputType: "COURSEWARE",
      jobType: "SLIDE_DECK",
      status: "PENDING",
      progress: 0,
      artifactCount: 0,
      createdAt: "2026-03-07T06:10:00Z",
    },
  ],
  "project-math-002": [
    {
      id: "job-math-1",
      projectId: "project-math-002",
      title: "AVL trees slides",
      outputType: "COURSEWARE",
      jobType: "SLIDE_DECK",
      status: "SUCCEEDED",
      progress: 100,
      artifactCount: 3,
      resultSummary: "Draft finished",
      createdAt: "2026-03-05T08:00:00Z",
      updatedAt: "2026-03-05T08:40:00Z",
      finishedAt: "2026-03-05T08:40:00Z",
    },
  ],
  "project-biology-003": [
    {
      id: "job-biology-0",
      projectId: "project-biology-003",
      title: "Hash tables slides v1",
      outputType: "COURSEWARE",
      jobType: "SLIDE_DECK",
      status: "SUCCEEDED",
      progress: 100,
      artifactCount: 3,
      resultSummary: "Exported the first PPTX, PDF, and HTML",
      createdAt: "2026-03-01T08:00:00Z",
      updatedAt: "2026-03-01T08:28:00Z",
      finishedAt: "2026-03-01T08:28:00Z",
    },
    {
      id: "job-biology-1",
      projectId: "project-biology-003",
      title: "Hash tables slides",
      outputType: "COURSEWARE",
      jobType: "SLIDE_DECK",
      status: "SUCCEEDED",
      progress: 100,
      artifactCount: 3,
      resultSummary: "Exported PPTX and PDF",
      createdAt: "2026-03-03T08:00:00Z",
      updatedAt: "2026-03-03T08:35:00Z",
      finishedAt: "2026-03-03T08:35:00Z",
    },
  ],
};

const demoParseJobs: Record<string, ParseJobSummary[]> = {
  "project-history-001": [
    {
      id: "parse-history-2",
      projectId: "project-history-001",
      materialIds: ["mat-history-2"],
      parseMode: "MEDIA_TRANSCRIPTION",
      status: "RUNNING",
      progress: 68,
      stage: "TRANSCRIPTION",
      createdAt: "2026-03-04T08:05:00Z",
      startedAt: "2026-03-04T08:06:00Z",
      resultSummary: {
        totalMaterials: 1,
        succeededMaterials: 0,
        failedMaterials: 0,
        totalFragments: 0,
      },
    },
    {
      id: "parse-history-1",
      projectId: "project-history-001",
      materialIds: ["mat-history-1", "mat-history-3"],
      parseMode: "STRUCTURE_FIRST",
      status: "SUCCEEDED",
      progress: 100,
      stage: "COMPLETED",
      createdAt: "2026-03-03T08:10:00Z",
      startedAt: "2026-03-03T08:11:00Z",
      finishedAt: "2026-03-03T09:00:00Z",
      resultSummary: {
        totalMaterials: 2,
        succeededMaterials: 2,
        failedMaterials: 0,
        totalFragments: 18,
        totalCharacters: 24_000,
      },
    },
  ],
  "project-math-002": [
    {
      id: "parse-math-3",
      projectId: "project-math-002",
      materialIds: ["mat-math-1"],
      parseMode: "AUTO",
      status: "SUCCEEDED",
      progress: 100,
      stage: "COMPLETED",
      createdAt: "2026-03-01T08:02:00Z",
      startedAt: "2026-03-01T08:03:00Z",
      finishedAt: "2026-03-01T08:20:00Z",
      resultSummary: {
        totalMaterials: 1,
        succeededMaterials: 1,
        failedMaterials: 0,
        totalFragments: 26,
        totalCharacters: 38_000,
      },
    },
    {
      id: "parse-math-2",
      projectId: "project-math-002",
      materialIds: ["mat-math-1"],
      parseMode: "OCR_ENHANCED",
      status: "FAILED",
      progress: 100,
      stage: "OCR_PROCESSING",
      createdAt: "2026-03-01T07:30:00Z",
      startedAt: "2026-03-01T07:32:00Z",
      finishedAt: "2026-03-01T07:36:00Z",
      errorMessage: "Layout recognition failed during OCR. The file was queued to parse again.",
      resultSummary: {
        totalMaterials: 1,
        succeededMaterials: 0,
        failedMaterials: 1,
        totalFragments: 0,
      },
    },
    {
      id: "parse-math-1",
      projectId: "project-math-002",
      materialIds: ["mat-math-1"],
      parseMode: "STRUCTURE_FIRST",
      status: "SUCCEEDED",
      progress: 100,
      stage: "COMPLETED",
      createdAt: "2026-03-01T06:55:00Z",
      startedAt: "2026-03-01T06:56:00Z",
      finishedAt: "2026-03-01T07:10:00Z",
      resultSummary: {
        totalMaterials: 1,
        succeededMaterials: 1,
        failedMaterials: 0,
        totalFragments: 24,
        totalCharacters: 36_000,
      },
    },
  ],
  "project-biology-003": [
    {
      id: "parse-biology-2",
      projectId: "project-biology-003",
      materialIds: ["mat-biology-1"],
      parseMode: "STRUCTURE_FIRST",
      status: "SUCCEEDED",
      progress: 100,
      stage: "COMPLETED",
      createdAt: "2026-02-28T08:05:00Z",
      startedAt: "2026-02-28T08:06:00Z",
      finishedAt: "2026-02-28T08:30:00Z",
      resultSummary: {
        totalMaterials: 1,
        succeededMaterials: 1,
        failedMaterials: 0,
        totalFragments: 20,
        totalCharacters: 18_000,
      },
    },
    {
      id: "parse-biology-1",
      projectId: "project-biology-003",
      materialIds: ["mat-biology-1"],
      parseMode: "AUTO",
      status: "SUCCEEDED",
      progress: 100,
      stage: "COMPLETED",
      createdAt: "2026-02-28T07:45:00Z",
      startedAt: "2026-02-28T07:46:00Z",
      finishedAt: "2026-02-28T08:00:00Z",
      resultSummary: {
        totalMaterials: 1,
        succeededMaterials: 1,
        failedMaterials: 0,
        totalFragments: 18,
        totalCharacters: 16_000,
      },
    },
  ],
};

const demoArtifacts: Record<string, ArtifactSummary[]> = {
  "project-history-001": [
    ...createDemoArtifacts({
      projectId: "project-history-001",
      generationJobId: "job-history-1",
      versionNo: 2,
      lessonTitle: "Binary search trees v2",
      outputType: "COURSEWARE",
      createdAt: "2026-03-07T06:15:00Z",
    }),
    ...createDemoArtifacts({
      projectId: "project-history-001",
      generationJobId: "job-history-0",
      versionNo: 1,
      lessonTitle: "Binary search trees v1",
      outputType: "COURSEWARE",
      createdAt: "2026-03-05T06:30:00Z",
    }),
  ],
  "project-math-002": [
    ...createDemoArtifacts({
      projectId: "project-math-002",
      generationJobId: "job-math-1",
      versionNo: 1,
      lessonTitle: "AVL trees",
      outputType: "COURSEWARE",
      createdAt: "2026-03-05T08:40:00Z",
    }),
  ],
  "project-biology-003": [
    ...createDemoArtifacts({
      projectId: "project-biology-003",
      generationJobId: "job-biology-1",
      versionNo: 2,
      lessonTitle: "Hash tables v2",
      outputType: "COURSEWARE",
      createdAt: "2026-03-03T08:35:00Z",
    }),
    ...createDemoArtifacts({
      projectId: "project-biology-003",
      generationJobId: "job-biology-0",
      versionNo: 1,
      lessonTitle: "Hash tables v1",
      outputType: "COURSEWARE",
      createdAt: "2026-03-01T08:28:00Z",
    }),
  ],
};

function isBrowser() {
  return typeof window !== "undefined";
}

function readProjects() {
  if (!isBrowser()) {
    return seededProjects;
  }

  const rawValue = window.localStorage.getItem(DEMO_PROJECTS_KEY);

  if (!rawValue) {
    window.localStorage.setItem(DEMO_PROJECTS_KEY, JSON.stringify(seededProjects));
    return seededProjects;
  }

  try {
    return JSON.parse(rawValue) as Project[];
  } catch {
    window.localStorage.setItem(DEMO_PROJECTS_KEY, JSON.stringify(seededProjects));
    return seededProjects;
  }
}

function saveProjects(projects: Project[]) {
  if (!isBrowser()) {
    return;
  }

  window.localStorage.setItem(DEMO_PROJECTS_KEY, JSON.stringify(projects));
}

function readMaterials() {
  if (!isBrowser()) {
    return demoMaterials;
  }

  const rawValue = window.localStorage.getItem(DEMO_MATERIALS_KEY);

  if (!rawValue) {
    window.localStorage.setItem(DEMO_MATERIALS_KEY, JSON.stringify(demoMaterials));
    return demoMaterials;
  }

  try {
    return JSON.parse(rawValue) as Record<string, MaterialDetail[]>;
  } catch {
    window.localStorage.setItem(DEMO_MATERIALS_KEY, JSON.stringify(demoMaterials));
    return demoMaterials;
  }
}

function saveMaterials(materials: Record<string, MaterialDetail[]>) {
  if (!isBrowser()) {
    return;
  }

  window.localStorage.setItem(DEMO_MATERIALS_KEY, JSON.stringify(materials));
}

function readParseJobs() {
  if (!isBrowser()) {
    return demoParseJobs;
  }

  const rawValue = window.localStorage.getItem(DEMO_PARSE_JOBS_KEY);

  if (!rawValue) {
    window.localStorage.setItem(DEMO_PARSE_JOBS_KEY, JSON.stringify(demoParseJobs));
    return demoParseJobs;
  }

  try {
    return JSON.parse(rawValue) as Record<string, ParseJobSummary[]>;
  } catch {
    window.localStorage.setItem(DEMO_PARSE_JOBS_KEY, JSON.stringify(demoParseJobs));
    return demoParseJobs;
  }
}

function saveParseJobs(parseJobs: Record<string, ParseJobSummary[]>) {
  if (!isBrowser()) {
    return;
  }

  window.localStorage.setItem(DEMO_PARSE_JOBS_KEY, JSON.stringify(parseJobs));
}

function readGenerationJobs() {
  if (!isBrowser()) {
    return demoGenerationJobs;
  }

  const rawValue = window.localStorage.getItem(DEMO_GENERATION_JOBS_KEY);

  if (!rawValue) {
    window.localStorage.setItem(DEMO_GENERATION_JOBS_KEY, JSON.stringify(demoGenerationJobs));
    return demoGenerationJobs;
  }

  try {
    return JSON.parse(rawValue) as Record<string, GenerationJobDetail[]>;
  } catch {
    window.localStorage.setItem(DEMO_GENERATION_JOBS_KEY, JSON.stringify(demoGenerationJobs));
    return demoGenerationJobs;
  }
}

function saveGenerationJobs(generationJobs: Record<string, GenerationJobDetail[]>) {
  if (!isBrowser()) {
    return;
  }

  window.localStorage.setItem(DEMO_GENERATION_JOBS_KEY, JSON.stringify(generationJobs));
}

function readArtifacts() {
  if (!isBrowser()) {
    return demoArtifacts;
  }

  const rawValue = window.localStorage.getItem(DEMO_ARTIFACTS_KEY);

  if (!rawValue) {
    window.localStorage.setItem(DEMO_ARTIFACTS_KEY, JSON.stringify(demoArtifacts));
    return demoArtifacts;
  }

  try {
    return JSON.parse(rawValue) as Record<string, ArtifactSummary[]>;
  } catch {
    window.localStorage.setItem(DEMO_ARTIFACTS_KEY, JSON.stringify(demoArtifacts));
    return demoArtifacts;
  }
}

function saveArtifacts(artifacts: Record<string, ArtifactSummary[]>) {
  if (!isBrowser()) {
    return;
  }

  window.localStorage.setItem(DEMO_ARTIFACTS_KEY, JSON.stringify(artifacts));
}

function buildFragmentAnchor(
  material: MaterialDetail,
  fragmentIndex: number,
): FragmentSummary["anchor"] {
  if (material.fileType === "PPTX") {
    return {
      anchorType: "SLIDE_BLOCK",
      locationLabel: `Slide ${fragmentIndex + 1}`,
      slide: fragmentIndex + 1,
      block: 1,
    };
  }

  if (material.fileType === "VIDEO" || material.fileType === "AUDIO") {
    return {
      anchorType: material.fileType === "VIDEO" ? "VIDEO_SEGMENT" : "AUDIO_SEGMENT",
      locationLabel: `Transcript segment ${fragmentIndex + 1}`,
      startMs: fragmentIndex * 30_000,
      endMs: fragmentIndex * 30_000 + 25_000,
    };
  }

  return {
    anchorType: "PAGE_PARAGRAPH",
    locationLabel: `Passage ${fragmentIndex + 1}`,
    page: fragmentIndex + 1,
    paragraph: 1,
  };
}

function buildFragmentType(
  material: MaterialDetail,
  fragmentIndex: number,
): FragmentSummary["fragmentType"] {
  if (material.fileType === "PPTX") {
    return fragmentIndex % 2 === 0 ? "TITLE" : "SLIDE_NOTE";
  }

  if (material.fileType === "VIDEO" || material.fileType === "AUDIO") {
    return material.fileType === "VIDEO" ? "VIDEO_TRANSCRIPT" : "AUDIO_TRANSCRIPT";
  }

  return fragmentIndex % 3 === 0 ? "TITLE" : "PARAGRAPH";
}

function buildDemoFragments(projectId: string): FragmentDetail[] {
  const project = readProjects().find((item) => item.id === projectId);
  const materials = (readMaterials()[projectId] ?? []).filter(
    (item) => item.parseStatus === "PARSED",
  );

  if (!project || materials.length === 0) {
    return [];
  }

  const totalCount = Math.max(project.metrics.fragmentCount, materials.length * 3);
  const baseCount = Math.floor(totalCount / materials.length);
  const remainder = totalCount % materials.length;

  return materials.flatMap((material, materialIndex) => {
    const fragmentCount = baseCount + (materialIndex < remainder ? 1 : 0);

    return Array.from({ length: fragmentCount }, (_, fragmentIndex) => {
      const id = `${material.id}-fragment-${fragmentIndex + 1}`;
      const fragmentType = buildFragmentType(material, fragmentIndex);
      const anchor = buildFragmentAnchor(material, fragmentIndex);
      const snippet = `Passage ${fragmentIndex + 1} from ${material.title}, ready to cite while generating.`;

      return {
        id,
        projectId,
        materialId: material.id,
        parseJobId: material.latestParseJobId,
        materialTitle: material.title,
        fragmentType,
        anchor,
        snippet,
        contentText: `${snippet} The full passage is kept here for the passage detail and search results.`,
        contentSummary: `${material.title} passage summary`,
        tokenCount: 120 + fragmentIndex * 8,
        keywords: [project.subject, project.chapterTitle ?? project.name, material.title],
        metadata: { language: material.language ?? "en" },
        createdAt: material.updatedAt,
        updatedAt: material.updatedAt,
      } satisfies FragmentDetail;
    });
  });
}

function syncProjectMetrics(projectId: string) {
  const projects = readProjects();
  const materials = readMaterials();
  const parseJobs = readParseJobs();
  const generationJobs = readGenerationJobs();
  const artifacts = readArtifacts();
  const updatedProjects = projects.map((project) => {
    if (project.id !== projectId) {
      return project;
    }

    return {
      ...project,
      updatedAt: new Date().toISOString(),
      metrics: {
        ...project.metrics,
        materialCount: (materials[projectId] ?? []).length,
        parsedMaterialCount: (materials[projectId] ?? []).filter(
          (item) => item.parseStatus === "PARSED",
        ).length,
        parseJobCount: (parseJobs[projectId] ?? []).length,
        generationJobCount: (generationJobs[projectId] ?? []).length,
        artifactCount: (artifacts[projectId] ?? []).length,
      },
    };
  });

  saveProjects(updatedProjects);
}

function adjustProjectFragmentCount(projectId: string, delta: number) {
  if (delta === 0) {
    return;
  }

  const projects = readProjects();
  saveProjects(
    projects.map((project) =>
      project.id === projectId
        ? {
            ...project,
            updatedAt: new Date().toISOString(),
            metrics: {
              ...project.metrics,
              fragmentCount: Math.max(0, project.metrics.fragmentCount + delta),
            },
          }
        : project,
    ),
  );
}

export async function demoLogin(username: string, password: string): Promise<SessionTokenData> {
  if (username !== "teacher01" || password !== "123456") {
    throw new Error("Demo account is teacher01 / 123456");
  }

  const session: SessionTokenData = {
    tokenType: "Bearer",
    accessToken: "demo-access-token",
    expiresIn: 7200,
    refreshToken: "demo-refresh-token",
    refreshExpiresIn: 604800,
    user: demoUser,
  };

  setStoredSession(session);
  return session;
}

export async function demoLogout() {
  clearStoredSession();
}

export async function demoGetCurrentUser(): Promise<UserProfile | null> {
  const session = getStoredSession();
  return session ? toUserProfile(session.user) : null;
}

export async function demoListProjects() {
  const items = readProjects().sort((left, right) => right.updatedAt.localeCompare(left.updatedAt));
  return {
    items,
    pageInfo: {
      page: 1,
      pageSize: items.length,
      total: items.length,
      totalPages: 1,
      hasNext: false,
    },
  };
}

export async function demoGetProject(projectId: string) {
  return readProjects().find((project) => project.id === projectId) ?? null;
}

export async function demoCreateProject(input: ProjectCreateInput) {
  const projects = readProjects();
  const now = new Date().toISOString();
  const project: Project = {
    id: `project-${Date.now()}`,
    name: input.name,
    subject: input.subject,
    gradeLevel: input.gradeLevel,
    semester: input.semester,
    chapterTitle: input.chapterTitle,
    description: input.description,
    status: "DRAFT",
    tags: input.tags ?? [],
    ownerUserId: demoUser.id,
    owner: demoUser,
    visibility: "PRIVATE",
    accessLevel: "OWNER",
    metrics: {
      materialCount: 0,
      parsedMaterialCount: 0,
      fragmentCount: 0,
      parseJobCount: 0,
      generationJobCount: 0,
      artifactCount: 0,
      interactiveResourceCount: 0,
    },
    createdAt: now,
    updatedAt: now,
  };

  saveProjects([project, ...projects]);
  return project;
}

export async function demoUpdateProject(projectId: string, input: ProjectUpdateInput) {
  const projects = readProjects();
  const existingProject = projects.find((project) => project.id === projectId);

  if (!existingProject) {
    return null;
  }

  const updatedProject: Project = {
    ...existingProject,
    ...input,
    tags: input.tags ?? existingProject.tags,
    updatedAt: new Date().toISOString(),
  };

  saveProjects(projects.map((project) => (project.id === projectId ? updatedProject : project)));

  return updatedProject;
}

export async function demoDeleteProject(projectId: string) {
  const projects = readProjects();
  const existingProject = projects.find((project) => project.id === projectId);

  if (!existingProject) {
    return;
  }

  saveProjects(projects.filter((project) => project.id !== projectId));

  const materials = readMaterials();
  delete materials[projectId];
  saveMaterials(materials);

  const parseJobs = readParseJobs();
  delete parseJobs[projectId];
  saveParseJobs(parseJobs);

  const generationJobs = readGenerationJobs();
  delete generationJobs[projectId];
  saveGenerationJobs(generationJobs);

  const artifacts = readArtifacts();
  delete artifacts[projectId];
  saveArtifacts(artifacts);
}

export async function demoListMaterials(projectId: string) {
  const items = readMaterials()[projectId] ?? [];
  return {
    items,
    pageInfo: {
      page: 1,
      pageSize: items.length,
      total: items.length,
      totalPages: 1,
      hasNext: false,
    },
  };
}

export async function demoGetMaterial(materialId: string): Promise<MaterialDetail> {
  const material = Object.values(readMaterials())
    .flatMap((items) => items)
    .find((item) => item.id === materialId);

  if (!material) {
    throw new Error("Material not found");
  }

  return material;
}

export async function demoGetMaterialAccessLink(materialId: string): Promise<AccessLink> {
  const material = await demoGetMaterial(materialId);
  const previewHtml = `<!doctype html><html lang="en"><head><meta charset="UTF-8" /><meta name="viewport" content="width=device-width, initial-scale=1.0" /><title>${material.title}</title><style>body{font-family:Arial,"PingFang SC","Noto Sans SC",sans-serif;background:#f5f5f5;margin:0;padding:24px;color:#111827}main{max-width:960px;margin:0 auto;background:#fff;border-radius:16px;padding:32px;box-shadow:0 10px 30px rgba(15,23,42,.08)}h1{margin:0 0 12px;font-size:28px}p{line-height:1.75;color:#4b5563}section{margin-top:24px;padding-top:24px;border-top:1px solid #e5e7eb}.badge{display:inline-block;padding:4px 10px;border-radius:999px;background:#eff6ff;color:#1d4ed8;font-size:12px;font-weight:700}</style></head><body><main><span class="badge">Demo Material</span><h1>${material.originalFileName ?? material.title}</h1><p>This is a demo material page for checking details, opening the original file, and downloading.</p><section><p>Title: ${material.title}</p><p>Type: ${material.fileType}</p><p>Parse status: ${material.parseStatus}</p><p>Updated: ${material.updatedAt}</p></section>${material.description ? `<section><p>${material.description}</p></section>` : ""}</main></body></html>`;

  return {
    url: `data:text/html;charset=utf-8,${encodeURIComponent(previewHtml)}`,
    method: "GET",
    accessType: "PREVIEW",
    expiresAt: new Date(Date.now() + 60 * 60 * 1000).toISOString(),
  };
}

export async function demoCreateMaterial(input: MaterialCreateInput) {
  const materials = readMaterials();
  const now = new Date().toISOString();
  const material: MaterialDetail = {
    id: `mat-${Date.now()}`,
    projectId: input.projectId,
    title: input.title?.trim() || input.file.name.replace(/\.[^.]+$/, ""),
    originalFileName: input.file.name,
    fileType: inferDemoFileType(input.file),
    mimeType: input.file.type || "application/octet-stream",
    fileSize: input.file.size,
    language: input.language ?? "en",
    parseStatus: "PARSED",
    storageProvider: "demo",
    storageKey: `materials/${input.projectId}/${input.file.name}`,
    versionLabel: input.versionLabel,
    tags: input.tags,
    createdAt: now,
    updatedAt: now,
    description: input.description,
    latestParsedAt: now,
  };

  materials[input.projectId] = [material, ...(materials[input.projectId] ?? [])];
  saveMaterials(materials);
  syncProjectMetrics(input.projectId);
  adjustProjectFragmentCount(input.projectId, 4);
  return material;
}

export async function demoListParseJobs(projectId: string) {
  const items = readParseJobs()[projectId] ?? [];
  return {
    items,
    pageInfo: {
      page: 1,
      pageSize: items.length,
      total: items.length,
      totalPages: 1,
      hasNext: false,
    },
  };
}

export async function demoGetParseJob(parseJobId: string): Promise<ParseJobDetail> {
  const parseJob = Object.values(readParseJobs())
    .flatMap((items) => items)
    .find((item) => item.id === parseJobId);

  if (!parseJob) {
    throw new Error("Parse job not found");
  }

  return parseJob;
}

export async function demoCreateParseJob(input: ParseJobCreateInput): Promise<ParseJobDetail> {
  const parseJobs = readParseJobs();
  const materials = readMaterials();
  const now = new Date().toISOString();
  const parseJobId = `parse-${Date.now()}`;
  const targetMaterialIds = new Set(input.materialIds);
  const projectMaterials = materials[input.projectId] ?? [];
  const previouslyParsedIds = new Set(
    projectMaterials.filter((item) => item.parseStatus === "PARSED").map((item) => item.id),
  );
  let newlyParsedCount = 0;

  materials[input.projectId] = projectMaterials.map((material) => {
    if (!targetMaterialIds.has(material.id)) {
      return material;
    }

    const nextMaterial: MaterialDetail = {
      ...material,
      parseStatus: "PARSED",
      latestParseJobId: parseJobId,
      latestParsedAt: now,
      updatedAt: now,
    };

    if (!previouslyParsedIds.has(material.id)) {
      newlyParsedCount += 1;
    }

    return nextMaterial;
  });

  const parseJob: ParseJobDetail = {
    id: parseJobId,
    projectId: input.projectId,
    materialIds: input.materialIds,
    parseMode: input.parseMode ?? "AUTO",
    status: "SUCCEEDED",
    progress: 100,
    stage: "COMPLETED",
    createdAt: now,
    startedAt: now,
    finishedAt: now,
    resultSummary: {
      totalMaterials: input.materialIds.length,
      succeededMaterials: input.materialIds.length,
      failedMaterials: 0,
      totalFragments: Math.max(4, input.materialIds.length * 4),
      totalCharacters: input.materialIds.length * 4_200,
    },
  };

  parseJobs[input.projectId] = [parseJob, ...(parseJobs[input.projectId] ?? [])];
  saveMaterials(materials);
  saveParseJobs(parseJobs);
  syncProjectMetrics(input.projectId);
  adjustProjectFragmentCount(input.projectId, newlyParsedCount * 4);
  return parseJob;
}

export async function demoUpdateParseJob(
  parseJobId: string,
  input: ParseJobUpdateInput,
): Promise<ParseJobDetail> {
  const parseJobs = readParseJobs();
  let updatedJob: ParseJobDetail | null = null;
  let updatedProjectId: string | null = null;

  for (const projectId of Object.keys(parseJobs)) {
    parseJobs[projectId] = (parseJobs[projectId] ?? []).map((job) => {
      if (job.id !== parseJobId) {
        return job;
      }

      updatedJob = {
        ...job,
        status: input.desiredStatus,
        finishedAt: new Date().toISOString(),
      } as ParseJobDetail;
      updatedProjectId = projectId;
      return updatedJob!;
    });
  }

  if (!updatedJob || !updatedProjectId) {
    throw new Error("Parse job not found");
  }

  saveParseJobs(parseJobs);
  syncProjectMetrics(updatedProjectId);
  return updatedJob;
}

export async function demoListFragments(projectId: string, params?: FragmentSearchParams) {
  const sortDirection = params?.sortDirection ?? "DESC";
  const keyword = params?.keyword?.trim().toLowerCase();
  const materialId = params?.materialId;
  const fragmentType = params?.fragmentType;
  const anchorType = params?.anchorType;
  const page = params?.page ?? 1;
  const pageSize = params?.pageSize ?? 8;

  const filteredItems = buildDemoFragments(projectId)
    .filter((fragment) => (materialId ? fragment.materialId === materialId : true))
    .filter((fragment) => (fragmentType ? fragment.fragmentType === fragmentType : true))
    .filter((fragment) => (anchorType ? fragment.anchor.anchorType === anchorType : true))
    .filter((fragment) => {
      if (!keyword) {
        return true;
      }

      return (
        fragment.snippet.toLowerCase().includes(keyword) ||
        fragment.materialTitle?.toLowerCase().includes(keyword) ||
        fragment.contentText?.toLowerCase().includes(keyword)
      );
    })
    .sort((left, right) =>
      sortDirection === "ASC"
        ? left.createdAt.localeCompare(right.createdAt)
        : right.createdAt.localeCompare(left.createdAt),
    );

  const startIndex = (page - 1) * pageSize;
  const items = filteredItems
    .slice(startIndex, startIndex + pageSize)
    .map<FragmentSummary>((fragment) => ({
      id: fragment.id,
      projectId: fragment.projectId,
      materialId: fragment.materialId,
      parseJobId: fragment.parseJobId,
      materialTitle: fragment.materialTitle,
      fragmentType: fragment.fragmentType,
      anchor: fragment.anchor,
      snippet: fragment.snippet,
      createdAt: fragment.createdAt,
      updatedAt: fragment.updatedAt,
    }));

  return {
    items,
    pageInfo: {
      page,
      pageSize,
      total: filteredItems.length,
      totalPages: Math.max(1, Math.ceil(filteredItems.length / pageSize)),
      hasNext: startIndex + pageSize < filteredItems.length,
    },
  };
}

export async function demoGetFragment(fragmentId: string): Promise<FragmentDetail> {
  const fragment = readProjects()
    .flatMap((project) => buildDemoFragments(project.id))
    .find((item) => item.id === fragmentId);

  if (!fragment) {
    throw new Error("Fragment not found");
  }

  return fragment;
}

export async function demoListGenerationJobs(projectId: string) {
  const { generationJobs } = advanceDemoGenerationState();
  const items = generationJobs[projectId] ?? [];
  return {
    items,
    pageInfo: {
      page: 1,
      pageSize: items.length,
      total: items.length,
      totalPages: 1,
      hasNext: false,
    },
  };
}

function buildGenerationJobDetail(job: GenerationJobDetail): GenerationJobDetail {
  if (job.contentProfile || job.selectionSummary || job.renderOptions) {
    return job;
  }

  const project = readProjects().find((item) => item.id === job.projectId);
  const artifacts = (readArtifacts()[job.projectId] ?? []).filter(
    (artifact) => artifact.generationJobId === job.id,
  );

  return {
    ...job,
    contentProfile: {
      lessonTitle: project?.chapterTitle ?? project?.name,
      chapterTitle: project?.chapterTitle,
      subject: project?.subject,
      gradeLevel: project?.gradeLevel,
      durationMinutes: 45,
    },
    sourceSelection: {
      mode: "UPLOAD",
      selectionMode: "MANUAL",
      materialIds: [],
      includeReferenceMaterial: false,
      citationMode: "NONE",
    },
    selectionSummary: {
      materialIds: [],
      materialCount: 0,
      totalSourceCount: 0,
      includeReferenceMaterial: false,
      warnings: [],
      resolutionMode: "UPLOAD_ONLY",
    },
    renderOptions: {
      includeCover: true,
      includeAgenda: job.outputType === "COURSEWARE",
      includeSummary: true,
      includeExercises: true,
      includeInteractiveResources: false,
      includeAnimations: job.outputType === "COURSEWARE",
      pageCount: job.outputType === "COURSEWARE" ? Math.max(artifacts.length * 6, 12) : undefined,
      exportFormats: job.outputType === "COURSEWARE" ? ["PDF", "HTML"] : ["DOCX", "HTML"],
    },
  };
}

export async function demoGetGenerationJob(generationJobId: string) {
  const { generationJobs } = advanceDemoGenerationState();
  const job = Object.values(generationJobs)
    .flatMap((items) => items)
    .find((item) => item.id === generationJobId);

  if (!job) {
    throw new Error("Generation job not found");
  }

  return buildGenerationJobDetail(job);
}

export async function demoListGenerationJobSources(generationJobId: string) {
  const job = await demoGetGenerationJob(generationJobId);
  const projectMaterials = readMaterials()[job.projectId] ?? [];
  const selectedIds =
    job.selectionSummary?.materialIds ??
    job.sourceSelection?.materialIds ??
    projectMaterials.map((item) => item.id);
  const items = projectMaterials
    .filter((material) => selectedIds.includes(material.id))
    .map<GenerationSourceSummary>((material, index) => ({
      id: `gsrc-${generationJobId}-${material.id}`,
      projectId: job.projectId,
      generationJobId,
      sourceType: "PROJECT_MATERIAL",
      fileName: material.originalFileName ?? material.title,
      mimeType: material.mimeType,
      fileSize: material.fileSize,
      versionNo: index + 1,
      checksum: `${material.id}-checksum`,
      storageProvider: material.storageProvider,
      storageKey: material.storageKey,
      status: material.parseStatus === "FAILED" ? "FAILED" : "PROCESSED",
      note: material.title,
      createdBy: demoUser.name,
      createdAt: material.createdAt,
      updatedAt: material.updatedAt,
    }));

  return {
    items,
    pageInfo: {
      page: 1,
      pageSize: items.length,
      total: items.length,
      totalPages: 1,
      hasNext: false,
    },
  };
}

export async function demoListGenerationJobArtifacts(generationJobId: string) {
  const { artifacts } = advanceDemoGenerationState();
  const items = Object.values(artifacts)
    .flatMap((artifacts) => artifacts)
    .filter((artifact) => artifact.generationJobId === generationJobId);

  return {
    items,
    pageInfo: {
      page: 1,
      pageSize: items.length,
      total: items.length,
      totalPages: 1,
      hasNext: false,
    },
  };
}

export async function demoCreateGenerationJob(
  _input: GenerationJobCreateInput,
): Promise<GenerationJobSummary> {
  throw new Error(DEMO_INSUFFICIENT_BALANCE_MESSAGE);
}

export async function demoListArtifacts(projectId: string) {
  const { artifacts } = advanceDemoGenerationState();
  const items = artifacts[projectId] ?? [];
  return {
    items,
    pageInfo: {
      page: 1,
      pageSize: items.length,
      total: items.length,
      totalPages: 1,
      hasNext: false,
    },
  };
}

export async function demoGetArtifact(artifactId: string): Promise<ArtifactDetail> {
  const { artifacts } = advanceDemoGenerationState();
  const artifact = Object.values(artifacts)
    .flatMap((items) => items)
    .find((item) => item.id === artifactId);

  if (!artifact) {
    throw new Error("Artifact not found");
  }

  return {
    ...artifact,
    checksum: `${artifact.id}-checksum`,
    previewSupported:
      artifact.mimeType.includes("html") ||
      artifact.mimeType.includes("pdf") ||
      artifact.mimeType.startsWith("text/"),
  };
}

export async function demoGetArtifactAccessLink(artifactId: string): Promise<AccessLink> {
  const { artifacts } = advanceDemoGenerationState();
  const artifact = Object.values(artifacts)
    .flatMap((items) => items)
    .find((item) => item.id === artifactId);

  if (artifact) {
    const previewHtml = `<!doctype html><html lang="en"><head><meta charset="UTF-8" /><meta name="viewport" content="width=device-width, initial-scale=1.0" /><title>${artifact.fileName}</title><style>body{font-family:Arial,"PingFang SC","Noto Sans SC",sans-serif;background:#f5f5f5;margin:0;padding:24px;color:#111827}main{max-width:960px;margin:0 auto;background:#fff;border-radius:16px;padding:32px;box-shadow:0 10px 30px rgba(15,23,42,.08)}h1{margin:0 0 12px;font-size:28px}p{line-height:1.75;color:#4b5563}section{margin-top:24px;padding-top:24px;border-top:1px solid #e5e7eb}.badge{display:inline-block;padding:4px 10px;border-radius:999px;background:#eff6ff;color:#1d4ed8;font-size:12px;font-weight:700}</style></head><body><main><span class="badge">Demo Preview</span><h1>${artifact.fileName}</h1><p>This is embedded demo preview content for the lesson, preview, and versions pages.</p><section><p>Artifact type: ${artifact.artifactType}</p><p>Version: ${artifact.versionNo}</p><p>Created: ${artifact.createdAt}</p></section><section><p>This placeholder will later be replaced by a real HTML, PDF, or document preview.</p></section></main></body></html>`;

    return {
      url: `data:text/html;charset=utf-8,${encodeURIComponent(previewHtml)}`,
      method: "GET",
      accessType: "PREVIEW",
      expiresAt: new Date(Date.now() + 60 * 60 * 1000).toISOString(),
    };
  }

  return {
    url: `https://example.com/demo-download/${artifactId}`,
    method: "GET",
    accessType: "DOWNLOAD",
    expiresAt: new Date(Date.now() + 60 * 60 * 1000).toISOString(),
  };
}

function inferDemoFileType(file: File): MaterialDetail["fileType"] {
  const lowerCaseName = file.name.toLowerCase();

  if (lowerCaseName.endsWith(".pdf")) {
    return "PDF";
  }

  if (lowerCaseName.endsWith(".docx") || lowerCaseName.endsWith(".doc")) {
    return "DOCX";
  }

  if (lowerCaseName.endsWith(".pptx") || lowerCaseName.endsWith(".ppt")) {
    return "PPTX";
  }

  if (file.type.startsWith("image/")) {
    return "IMAGE";
  }

  if (file.type.startsWith("audio/")) {
    return "AUDIO";
  }

  if (file.type.startsWith("video/")) {
    return "VIDEO";
  }

  return "PDF";
}
