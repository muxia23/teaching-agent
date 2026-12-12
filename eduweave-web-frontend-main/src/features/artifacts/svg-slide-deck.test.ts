import { describe, expect, it } from "@voidzero-dev/vite-plus-test";

import { buildArtifactPreviewCandidates, buildArtifactVersionGroups } from "@/features/artifacts/artifact-utils";
import { parseSvgSlidePages } from "@/features/artifacts/svg-slide-deck";
import type { ArtifactSummary } from "@/services/api/types";

function artifact(overrides: Partial<ArtifactSummary>): ArtifactSummary {
  return {
    id: "a",
    projectId: "p",
    generationJobId: "job-1",
    artifactType: "COURSEWARE_PPTX",
    fileName: "deck.pptx",
    mimeType: "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    fileSize: 1000,
    versionNo: 1,
    storageProvider: "stub",
    storageKey: "k",
    createdAt: "2026-11-25T00:00:00Z",
    ...overrides,
  };
}

describe("parseSvgSlidePages", () => {
  it("returns pages sorted by index and drops malformed entries", () => {
    const pages = parseSvgSlidePages(
      JSON.stringify({ pages: [{ index: 2, svg: "<svg>2</svg>" }, { index: 1, svg: "<svg>1</svg>" }, { index: 3 }] }),
    );
    expect(pages.map((page) => page.index)).toEqual([1, 2]);
  });

  it("returns an empty list when pages are missing", () => {
    expect(parseSvgSlidePages("{}")).toEqual([]);
  });
});

describe("pptmaster slide artifacts", () => {
  const pptx = artifact({ id: "pptx", previewSupported: false });
  const pages = artifact({
    id: "pages",
    artifactType: "COURSEWARE_SVG_PAGES",
    fileName: "deck.pages.json",
    mimeType: "application/json",
    previewSupported: true,
  });

  it("keeps the PPTX as the main file and previews the SVG pages", () => {
    const [group] = buildArtifactVersionGroups([pages, pptx], "COURSEWARE");
    expect(group.primaryArtifact.id).toBe("pptx");
    const [first] = buildArtifactPreviewCandidates([pptx, pages]);
    expect(first).toEqual({ artifact: pages, mode: "native" });
  });

  it("counts only the PPTX as an export file", () => {
    const [group] = buildArtifactVersionGroups([pages, pptx], "COURSEWARE");
    expect(group.exportArtifacts.map((item) => item.id)).toEqual(["pptx"]);
    expect(group.artifacts).toHaveLength(2);
    expect(group.totalFileSize).toBe(pptx.fileSize);
  });
});
