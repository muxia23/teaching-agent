import { describe, expect, it } from "@voidzero-dev/vite-plus-test";

import {
  buildArtifactChangeSummary,
  buildArtifactVersionGroups,
  buildOfficePreviewUrl,
  canUseOfficePreviewSourceUrl,
  canUseOfficePreviewArtifact,
  getArtifactPreviewMode,
  isInternalArtifact,
} from "@/features/artifacts/artifact-utils";
import type { ArtifactSummary } from "@/services/api/types";

const artifacts: ArtifactSummary[] = [
  {
    id: "art-v2-pptx",
    projectId: "project-1",
    generationJobId: "job-2",
    artifactType: "COURSEWARE_PPTX",
    fileName: "binary-search-trees-v2.pptx",
    mimeType: "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    fileSize: 1_600_000,
    versionNo: 2,
    storageProvider: "demo",
    storageKey: "artifacts/v2.pptx",
    createdAt: "2026-03-07T06:00:00Z",
  },
  {
    id: "art-v2-html",
    projectId: "project-1",
    generationJobId: "job-2",
    artifactType: "COURSEWARE_HTML",
    fileName: "binary-search-trees-v2.html",
    mimeType: "text/html",
    fileSize: 220_000,
    versionNo: 2,
    storageProvider: "demo",
    storageKey: "artifacts/v2.html",
    createdAt: "2026-03-07T06:00:00Z",
  },
  {
    id: "art-v1-pdf",
    projectId: "project-1",
    generationJobId: "job-1",
    artifactType: "COURSEWARE_PDF",
    fileName: "binary-search-trees-v1.pdf",
    mimeType: "application/pdf",
    fileSize: 1_100_000,
    versionNo: 1,
    storageProvider: "demo",
    storageKey: "artifacts/v1.pdf",
    createdAt: "2026-03-05T06:00:00Z",
  },
  {
    id: "art-v1-html",
    projectId: "project-1",
    generationJobId: "job-1",
    artifactType: "COURSEWARE_HTML",
    fileName: "binary-search-trees-v1.html",
    mimeType: "text/html",
    fileSize: 180_000,
    versionNo: 1,
    storageProvider: "demo",
    storageKey: "artifacts/v1.html",
    createdAt: "2026-03-05T06:00:00Z",
  },
];

describe("artifact utils", () => {
  it("groups same-version artifacts and prefers native open file with companion preview", () => {
    const versionGroups = buildArtifactVersionGroups(artifacts, "COURSEWARE");

    expect(
      JSON.stringify(
        versionGroups.map((group) => ({
          versionNo: group.versionNo,
          primaryArtifact: group.primaryArtifact.artifactType,
          previewArtifact: group.previewArtifact?.artifactType,
          fileCount: group.artifacts.length,
        })),
      ),
    ).toBe(
      JSON.stringify([
        {
          versionNo: 2,
          primaryArtifact: "COURSEWARE_PPTX",
          previewArtifact: "COURSEWARE_HTML",
          fileCount: 2,
        },
        {
          versionNo: 1,
          primaryArtifact: "COURSEWARE_PDF",
          previewArtifact: "COURSEWARE_HTML",
          fileCount: 2,
        },
      ]),
    );
  });

  it("builds readable change summaries between versions", () => {
    const [currentGroup, previousGroup] = buildArtifactVersionGroups(artifacts, "COURSEWARE");

    expect(JSON.stringify(buildArtifactChangeSummary(currentGroup!, previousGroup!))).toBe(
      JSON.stringify([
        "Export set changed from Slides PDF / Web preview to Slides PPTX / Web preview",
        "Total file size increased by 527 KB",
      ]),
    );
  });

  it("supports office viewer fallback for docx and pptx links", () => {
    expect(
      canUseOfficePreviewArtifact({
        mimeType: "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
      }),
    ).toBe(true);
    expect(
      canUseOfficePreviewArtifact({
        mimeType: "application/vnd.openxmlformats-officedocument.presentationml.presentation",
      }),
    ).toBe(true);
    expect(
      getArtifactPreviewMode({
        ...artifacts[0]!,
      }),
    ).toBe("office");
    expect(canUseOfficePreviewSourceUrl("https://example.com/courseware.pptx")).toBe(true);
    expect(buildOfficePreviewUrl("https://example.com/courseware.pptx")).toBe(
      "https://view.officeapps.live.com/op/embed.aspx?src=https%3A%2F%2Fexample.com%2Fcourseware.pptx",
    );
    expect(canUseOfficePreviewSourceUrl("http://127.0.0.1:8080/courseware.pptx")).toBe(false);
    expect(canUseOfficePreviewSourceUrl("https://10.0.0.8/courseware.pptx")).toBe(false);
    expect(buildOfficePreviewUrl("http://127.0.0.1:8080/courseware.pptx")).toBe(null);
    expect(buildOfficePreviewUrl("data:text/html,preview")).toBe(null);
  });

  it("marks direct office artifacts as preview candidates when no html companion exists", () => {
    const [group] = buildArtifactVersionGroups([
      {
        id: "art-pptx-only",
        projectId: "project-1",
        generationJobId: "job-pptx",
        artifactType: "COURSEWARE_PPTX",
        fileName: "slides.pptx",
        mimeType: "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        fileSize: 320_000,
        versionNo: 3,
        storageProvider: "oss",
        storageKey: "artifacts/slides.pptx",
        createdAt: "2026-03-08T06:00:00Z",
      },
    ]);

    expect(group?.previewArtifact?.artifactType).toBe("COURSEWARE_PPTX");
    expect(group?.primaryArtifact.artifactType).toBe("COURSEWARE_PPTX");
  });
});

describe("isInternalArtifact", () => {
  it("keeps the in-page slide preview and intermediate files out of exports", () => {
    expect(isInternalArtifact("COURSEWARE_SVG_PAGES")).toBe(true);
    expect(isInternalArtifact("INTERMEDIATE_FILE")).toBe(true);
    expect(isInternalArtifact("COURSEWARE_PPTX")).toBe(false);
  });
});
