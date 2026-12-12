import { describe, expect, it } from "@voidzero-dev/vite-plus-test";

import {
  buildProjectSummary,
  buildRecentArtifacts,
  buildRecentJobs,
  filterProjects,
  groupProjectsByStatus,
  sortProjects,
} from "@/features/projects/project-dashboard";
import type { ArtifactSummary, GenerationJobSummary, Project } from "@/services/api/types";

const projects: Project[] = [
  {
    id: "project-1",
    name: "Binary search trees",
    subject: "Data structures",
    gradeLevel: "Year 2",
    chapterTitle: "Search trees",
    description: "Search-tree lesson",
    status: "ACTIVE",
    tags: ["data structures", "search"],
    owner: { id: "user-1", name: "Alex Chen" },
    metrics: {
      materialCount: 3,
      parsedMaterialCount: 3,
      fragmentCount: 10,
      parseJobCount: 1,
      generationJobCount: 2,
      artifactCount: 2,
      interactiveResourceCount: 0,
    },
    createdAt: "2026-03-01T08:00:00Z",
    updatedAt: "2026-03-07T08:00:00Z",
  },
  {
    id: "project-2",
    name: "AVL trees",
    subject: "Data structures",
    gradeLevel: "Year 2",
    chapterTitle: "Balanced trees",
    description: "Rotation examples",
    status: "DRAFT",
    tags: ["trees"],
    owner: { id: "user-1", name: "Alex Chen" },
    metrics: {
      materialCount: 2,
      parsedMaterialCount: 2,
      fragmentCount: 8,
      parseJobCount: 1,
      generationJobCount: 1,
      artifactCount: 1,
      interactiveResourceCount: 0,
    },
    createdAt: "2026-03-02T08:00:00Z",
    updatedAt: "2026-03-05T08:00:00Z",
  },
];

const generationJobs: Array<{ items: GenerationJobSummary[] }> = [
  {
    items: [
      {
        id: "job-1",
        projectId: "project-1",
        title: "Binary search trees slides",
        outputType: "COURSEWARE",
        status: "RUNNING",
        progress: 60,
        artifactCount: 1,
        createdAt: "2026-03-07T06:00:00Z",
        updatedAt: "2026-03-07T06:20:00Z",
      },
    ],
  },
  {
    items: [
      {
        id: "job-2",
        projectId: "project-2",
        title: "AVL trees slides",
        outputType: "COURSEWARE",
        status: "SUCCEEDED",
        progress: 100,
        artifactCount: 1,
        createdAt: "2026-03-05T06:00:00Z",
        updatedAt: "2026-03-05T06:30:00Z",
      },
    ],
  },
];

const artifacts: Array<{ items: ArtifactSummary[] }> = [
  {
    items: [
      {
        id: "artifact-1",
        projectId: "project-1",
        generationJobId: "job-1",
        artifactType: "COURSEWARE_HTML",
        fileName: "binary-search-trees-preview.html",
        mimeType: "text/html",
        fileSize: 123456,
        versionNo: 2,
        storageProvider: "demo",
        storageKey: "artifacts/1",
        createdAt: "2026-03-07T06:15:00Z",
      },
    ],
  },
  {
    items: [
      {
        id: "artifact-2",
        projectId: "project-2",
        generationJobId: "job-2",
        artifactType: "COURSEWARE_PPTX",
        fileName: "avl-trees-slides.pptx",
        mimeType: "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        fileSize: 654321,
        versionNo: 1,
        storageProvider: "demo",
        storageKey: "artifacts/2",
        createdAt: "2026-03-05T06:30:00Z",
      },
    ],
  },
];

describe("project dashboard helpers", () => {
  it("builds aggregated project summary", () => {
    expect(JSON.stringify(buildProjectSummary(projects))).toBe(
      JSON.stringify({
        total: 2,
        active: 1,
        draft: 1,
        archived: 0,
        materials: 5,
        artifacts: 3,
        jobs: 3,
      }),
    );
  });

  it("filters projects by keyword and status", () => {
    expect(filterProjects(projects, "binary", "ALL").length).toBe(1);
    expect(filterProjects(projects, "", "DRAFT")[0]?.id).toBe("project-2");
    expect(filterProjects(projects, "search", "ACTIVE")[0]?.id).toBe("project-1");
  });

  it("sorts and groups projects for project list rendering", () => {
    const sortedByName = sortProjects(projects, "NAME_ASC");
    const sortedByCreated = sortProjects(projects, "CREATED_DESC");
    const groupedProjects = groupProjectsByStatus(projects);

    expect(sortedByName[0]?.id).toBe("project-2");
    expect(sortedByCreated[0]?.id).toBe("project-2");
    expect(groupedProjects[0]?.status).toBe("ACTIVE");
    expect(groupedProjects[1]?.status).toBe("DRAFT");
  });

  it("builds recent jobs with project names and recency order", () => {
    const recentJobs = buildRecentJobs(projects, generationJobs);

    expect(recentJobs[0]?.id).toBe("job-1");
    expect(recentJobs[0]?.projectName).toBe(projects[0]?.name);
    expect(recentJobs[1]?.projectName).toBe(projects[1]?.name);
  });

  it("builds recent artifacts with project names and recency order", () => {
    const recentArtifacts = buildRecentArtifacts(projects, artifacts);

    expect(recentArtifacts[0]?.id).toBe("artifact-1");
    expect(recentArtifacts[0]?.projectName).toBe(projects[0]?.name);
    expect(recentArtifacts[1]?.projectName).toBe(projects[1]?.name);
  });
});
