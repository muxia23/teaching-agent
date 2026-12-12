import { formatFileSize } from "@/lib/format";
import type { ArtifactDetail, ArtifactSummary } from "@/services/api/types";

export type ArtifactFamily = "COURSEWARE" | "GAME" | "ANIMATION";
export type ArtifactPreviewMode = "native" | "office";
export type ArtifactPreviewCandidate = {
  artifact: ArtifactSummary;
  mode: ArtifactPreviewMode;
};

export type ArtifactVersionGroup = {
  id: string;
  family: ArtifactFamily;
  versionNo: number;
  generationJobId: string;
  createdAt: string;
  artifacts: ArtifactSummary[];
  primaryArtifact: ArtifactSummary;
  previewArtifact: ArtifactSummary | null;
  /** The files a teacher downloads; leaves out the in-page preview and intermediate files. */
  exportArtifacts: ArtifactSummary[];
  totalFileSize: number;
};

const artifactOpenPriority: Record<ArtifactSummary["artifactType"], number> = {
  PPTX: 0,
  PDF: 1,
  DOCX: 1,
  MARKDOWN: 3,
  COURSEWARE_PPTX: 0,
  COURSEWARE_PDF: 1,
  COURSEWARE_HTML: 2,
  COURSEWARE_MARKDOWN: 3,
  COURSEWARE_SVG_PAGES: 4,
  GAME_HTML: 0,
  ANIMATION_HTML: 0,
  INTERMEDIATE_FILE: 99,
};

const artifactPreviewPriority: Record<ArtifactSummary["artifactType"], number> = {
  PDF: 1,
  DOCX: 1,
  MARKDOWN: 2,
  PPTX: 3,
  COURSEWARE_SVG_PAGES: 0,
  COURSEWARE_HTML: 0,
  COURSEWARE_PDF: 1,
  COURSEWARE_MARKDOWN: 2,
  COURSEWARE_PPTX: 3,
  GAME_HTML: 0,
  ANIMATION_HTML: 0,
  INTERMEDIATE_FILE: 99,
};

export function getArtifactFamily(artifactType: ArtifactSummary["artifactType"]): ArtifactFamily {
  if (artifactType.startsWith("COURSEWARE_")) {
    return "COURSEWARE";
  }

  if (artifactType.startsWith("GAME_")) {
    return "GAME";
  }

  if (artifactType.startsWith("ANIMATION_")) {
    return "ANIMATION";
  }

  return "COURSEWARE";
}

/** Files the app keeps for itself (the in-page slide preview, intermediate files); not offered as exports. */
export function isInternalArtifact(artifactType: ArtifactSummary["artifactType"]) {
  return artifactType === "COURSEWARE_SVG_PAGES" || artifactType === "INTERMEDIATE_FILE";
}

export function getArtifactTypeLabel(artifactType: ArtifactSummary["artifactType"]) {
  if (artifactType === "COURSEWARE_HTML") {
    return "Web preview";
  }

  if (artifactType === "COURSEWARE_PDF") {
    return "Slides PDF";
  }

  if (artifactType === "COURSEWARE_PPTX") {
    return "Slides PPTX";
  }

  if (artifactType === "COURSEWARE_SVG_PAGES") {
    return "Slide preview";
  }

  if (artifactType === "PPTX") {
    return "PPTX file";
  }

  if (artifactType === "PDF") {
    return "PDF file";
  }

  if (artifactType === "DOCX") {
    return "Word document";
  }

  if (artifactType === "GAME_HTML") {
    return "Game preview";
  }

  if (artifactType === "ANIMATION_HTML") {
    return "Animation preview";
  }

  if (artifactType === "INTERMEDIATE_FILE") {
    return "Intermediate file";
  }

  return "Markdown";
}

function sortArtifactsByPriority(
  artifacts: ArtifactSummary[],
  priorityMap: Record<string, number>,
) {
  return [...artifacts].sort((left, right) => {
    const typePriority =
      (priorityMap[left.artifactType] ?? 99) - (priorityMap[right.artifactType] ?? 99);

    if (typePriority !== 0) {
      return typePriority;
    }

    return left.fileName.localeCompare(right.fileName, "zh-CN");
  });
}

function canInlinePreviewByMimeType(mimeType: string) {
  return (
    mimeType.includes("html") ||
    mimeType.includes("pdf") ||
    mimeType.startsWith("image/") ||
    mimeType.startsWith("audio/") ||
    mimeType.startsWith("video/") ||
    mimeType.startsWith("text/")
  );
}

function isOfficeDocumentMimeType(mimeType: string) {
  return (
    mimeType === "application/vnd.openxmlformats-officedocument.presentationml.presentation" ||
    mimeType === "application/vnd.openxmlformats-officedocument.wordprocessingml.document" ||
    mimeType === "application/vnd.ms-powerpoint" ||
    mimeType === "application/msword"
  );
}

function isIpv4Hostname(hostname: string) {
  if (!/^\d{1,3}(?:\.\d{1,3}){3}$/.test(hostname)) {
    return false;
  }

  return hostname.split(".").every((segment) => {
    const value = Number.parseInt(segment, 10);
    return value >= 0 && value <= 255;
  });
}

function isPrivateIpv4Hostname(hostname: string) {
  if (!isIpv4Hostname(hostname)) {
    return false;
  }

  const [first, second] = hostname.split(".").map((segment) => Number.parseInt(segment, 10));

  return (
    first === 0 ||
    first === 10 ||
    first === 127 ||
    (first === 169 && second === 254) ||
    (first === 172 && second >= 16 && second <= 31) ||
    (first === 192 && second === 168)
  );
}

function isPrivateIpv6Hostname(hostname: string) {
  const normalized = hostname.trim().toLowerCase();

  return (
    normalized === "::1" ||
    normalized.startsWith("fc") ||
    normalized.startsWith("fd") ||
    normalized.startsWith("fe80:")
  );
}

function isObviouslyLocalHostname(hostname: string) {
  const normalized = hostname.trim().toLowerCase();

  if (!normalized) {
    return true;
  }

  if (
    normalized === "localhost" ||
    normalized === "host.docker.internal" ||
    normalized.endsWith(".localhost") ||
    normalized.endsWith(".local") ||
    normalized.endsWith(".localdomain") ||
    normalized.endsWith(".internal") ||
    normalized.endsWith(".lan") ||
    normalized.endsWith(".home")
  ) {
    return true;
  }

  if (isPrivateIpv4Hostname(normalized) || isPrivateIpv6Hostname(normalized)) {
    return true;
  }

  return !normalized.includes(".") && !isIpv4Hostname(normalized) && !normalized.includes(":");
}

export function canInlinePreviewArtifact(
  artifact: Pick<ArtifactSummary, "mimeType" | "previewSupported">,
  detail?: Pick<ArtifactDetail, "previewSupported">,
) {
  const explicitPreviewSupport = detail?.previewSupported ?? artifact.previewSupported;

  if (explicitPreviewSupport === true) {
    return true;
  }

  if (explicitPreviewSupport === false) {
    return false;
  }

  return canInlinePreviewByMimeType(artifact.mimeType);
}

export function canUseOfficePreviewArtifact(artifact: Pick<ArtifactSummary, "mimeType">) {
  return isOfficeDocumentMimeType(artifact.mimeType);
}

export function getArtifactPreviewMode(
  artifact: ArtifactSummary,
  detail?: Pick<ArtifactDetail, "previewSupported">,
): ArtifactPreviewMode | null {
  if (canInlinePreviewArtifact(artifact, detail)) {
    return "native";
  }

  if (canUseOfficePreviewArtifact(artifact)) {
    return "office";
  }

  return null;
}

export function canUseOfficePreviewSourceUrl(sourceUrl: string) {
  try {
    const url = new URL(sourceUrl);

    if (url.protocol !== "http:" && url.protocol !== "https:") {
      return false;
    }

    return !isObviouslyLocalHostname(url.hostname);
  } catch {
    return false;
  }
}

export function buildOfficePreviewUrl(sourceUrl: string) {
  if (!canUseOfficePreviewSourceUrl(sourceUrl)) {
    return null;
  }

  const normalizedSourceUrl = new URL(sourceUrl).toString();

  return `https://view.officeapps.live.com/op/embed.aspx?src=${encodeURIComponent(normalizedSourceUrl)}`;
}

export function buildArtifactPreviewCandidates(
  artifacts: ArtifactSummary[],
): ArtifactPreviewCandidate[] {
  const seenArtifactIds = new Set<string>();

  return sortArtifactsByPriority(artifacts, artifactPreviewPriority).flatMap((artifact) => {
    if (seenArtifactIds.has(artifact.id)) {
      return [];
    }
    seenArtifactIds.add(artifact.id);

    const mode = getArtifactPreviewMode(artifact);
    if (!mode) {
      return [];
    }

    return [{ artifact, mode }];
  });
}

export function buildArtifactVersionGroups(
  artifacts: ArtifactSummary[],
  family?: ArtifactFamily,
): ArtifactVersionGroup[] {
  const artifactGroups = artifacts.reduce<Map<string, ArtifactSummary[]>>((allGroups, artifact) => {
    const artifactFamily = getArtifactFamily(artifact.artifactType);

    if (family && artifactFamily !== family) {
      return allGroups;
    }

    const groupKey = `${artifactFamily}:${artifact.versionNo}`;
    const groupArtifacts = allGroups.get(groupKey) ?? [];

    groupArtifacts.push(artifact);
    allGroups.set(groupKey, groupArtifacts);

    return allGroups;
  }, new Map());

  return Array.from(artifactGroups.entries())
    .map(([groupKey, groupArtifacts]) => {
      const [artifactFamily] = groupKey.split(":") as [ArtifactFamily, string];
      const sortedForOpen = sortArtifactsByPriority(groupArtifacts, artifactOpenPriority);
      const sortedForPreview = sortArtifactsByPriority(groupArtifacts, artifactPreviewPriority);
      const exportArtifacts = sortedForOpen.filter((artifact) => !isInternalArtifact(artifact.artifactType));
      const primaryArtifact = sortedForOpen[0] ?? groupArtifacts[0];
      const previewArtifact =
        sortedForPreview.find((artifact) => getArtifactPreviewMode(artifact) !== null) ?? null;
      const createdAt =
        [...groupArtifacts].sort(
          (left, right) => new Date(right.createdAt).getTime() - new Date(left.createdAt).getTime(),
        )[0]?.createdAt ?? primaryArtifact.createdAt;

      return {
        id: groupKey,
        family: artifactFamily,
        versionNo: primaryArtifact.versionNo,
        generationJobId: primaryArtifact.generationJobId,
        createdAt,
        artifacts: sortArtifactsByPriority(groupArtifacts, artifactOpenPriority),
        exportArtifacts,
        primaryArtifact,
        previewArtifact,
        totalFileSize: exportArtifacts.reduce((total, artifact) => total + artifact.fileSize, 0),
      };
    })
    .sort((left, right) => right.versionNo - left.versionNo);
}

export function buildArtifactChangeSummary(
  currentGroup: ArtifactVersionGroup,
  previousGroup: ArtifactVersionGroup | null,
) {
  if (!previousGroup) {
    return ["First version. This sets the base export structure."];
  }

  const summary: string[] = [];
  const currentTypes = currentGroup.exportArtifacts.map((artifact) =>
    getArtifactTypeLabel(artifact.artifactType),
  );
  const previousTypes = previousGroup.exportArtifacts.map((artifact) =>
    getArtifactTypeLabel(artifact.artifactType),
  );

  if (currentTypes.join(" / ") !== previousTypes.join(" / ")) {
    summary.push(
      `Export set changed from ${previousTypes.join(" / ")} to ${currentTypes.join(" / ")}`,
    );
  }

  const fileCountDelta = currentGroup.exportArtifacts.length - previousGroup.exportArtifacts.length;

  if (fileCountDelta > 0) {
    summary.push(`Added ${fileCountDelta} export files`);
  } else if (fileCountDelta < 0) {
    summary.push(`Removed ${Math.abs(fileCountDelta)} export files`);
  }

  const fileSizeDelta = currentGroup.totalFileSize - previousGroup.totalFileSize;

  if (fileSizeDelta !== 0) {
    summary.push(
      `Total file size ${fileSizeDelta > 0 ? "increased" : "decreased"} by ${formatFileSize(Math.abs(fileSizeDelta))}`,
    );
  }

  if (currentGroup.previewArtifact?.artifactType !== previousGroup.previewArtifact?.artifactType) {
    summary.push(
      `In-page preview changed from ${previousGroup.previewArtifact ? getArtifactTypeLabel(previousGroup.previewArtifact.artifactType) : "not previewable"} to ${currentGroup.previewArtifact ? getArtifactTypeLabel(currentGroup.previewArtifact.artifactType) : "not previewable"}`,
    );
  }

  return summary.length > 0
    ? summary
    : ["The export structure matches the previous version. The content itself is what changed."];
}

export function getArtifactGroupRoute(group: ArtifactVersionGroup) {
  if (group.family === "COURSEWARE") {
    return "ppt";
  }

  if (group.family === "GAME") {
    return "game";
  }

  return "animation";
}
