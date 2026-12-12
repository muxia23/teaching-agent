import { getPreferredArtifactId, setPreferredArtifactId } from "@/features/artifacts/version-state";
import { isDemoMode } from "@/lib/env";
import { httpFetch, httpRequest, toJsonBody } from "@/services/api/http-client";
import type {
  AccessLink,
  ArtifactDetail,
  ArtifactListParams,
  ArtifactSummary,
  PageData,
  PrimaryArtifact,
  SuccessEnvelope,
  VersionPreference,
  VersionPreferenceFamily,
} from "@/services/api/types";
import {
  demoGetArtifact,
  demoGetArtifactAccessLink,
  demoListArtifacts,
} from "@/services/demo/demo-data";

function buildArtifactsQueryString(params: ArtifactListParams | undefined) {
  const searchParams = new URLSearchParams();

  if (!params) {
    return "";
  }

  if (params.page) {
    searchParams.set("page", `${params.page}`);
  }

  if (params.pageSize) {
    searchParams.set("pageSize", `${params.pageSize}`);
  }

  if (params.sortDirection) {
    searchParams.set("sortDirection", params.sortDirection);
  }

  if (params.artifactType) {
    searchParams.set("artifactType", params.artifactType);
  }

  if (params.generationJobId) {
    searchParams.set("generationJobId", params.generationJobId);
  }

  const queryString = searchParams.toString();
  return queryString ? `?${queryString}` : "";
}

export async function listProjectArtifacts(projectId: string, params?: ArtifactListParams) {
  if (isDemoMode) {
    return demoListArtifacts(projectId);
  }

  const response = await httpRequest<SuccessEnvelope<PageData<ArtifactSummary>>>(
    `/projects/${projectId}/artifacts${buildArtifactsQueryString(params)}`,
  );
  return response.data;
}

export async function getArtifact(artifactId: string) {
  if (isDemoMode) {
    return demoGetArtifact(artifactId);
  }

  const response = await httpRequest<SuccessEnvelope<ArtifactDetail>>(`/artifacts/${artifactId}`);
  return response.data;
}

export async function getArtifactAccessLink(artifactId: string) {
  if (isDemoMode) {
    return demoGetArtifactAccessLink(artifactId);
  }

  const response = await httpRequest<SuccessEnvelope<AccessLink>>(
    `/artifacts/${artifactId}/access-link`,
  );
  return response.data;
}

const preferenceFamilies: VersionPreferenceFamily[] = ["COURSEWARE"];

export async function listVersionPreferences(projectId: string) {
  if (isDemoMode) {
    return preferenceFamilies.flatMap((family) => {
      const artifactId = getPreferredArtifactId(projectId, family);
      return artifactId ? [{ family, artifactId }] : [];
    });
  }

  const response = await httpRequest<SuccessEnvelope<VersionPreference[]>>(
    `/projects/${projectId}/version-preferences`,
  );
  return response.data;
}

export async function setVersionPreference(
  projectId: string,
  input: { family: VersionPreferenceFamily; artifactId: string },
) {
  if (isDemoMode) {
    setPreferredArtifactId(projectId, input.family, input.artifactId);
    return { family: input.family, artifactId: input.artifactId };
  }

  const response = await httpRequest<SuccessEnvelope<VersionPreference>>(
    `/projects/${projectId}/version-preferences`,
    {
      method: "PUT",
      ...toJsonBody(input),
    },
  );
  return response.data;
}

export async function saveRevision(
  projectId: string,
  input: { sourceArtifactId: string; text: string },
) {
  if (isDemoMode) {
    throw new Error("Editing is unavailable in demo mode.");
  }

  const response = await httpRequest<SuccessEnvelope<ArtifactSummary[]>>(
    `/projects/${projectId}/revisions`,
    {
      method: "POST",
      ...toJsonBody(input),
    },
  );
  return response.data;
}

export type DeckBlock =
  | { type: "heading"; text: string }
  | { type: "paragraph"; text: string }
  | { type: "bullets"; items: Array<string | { text: string; items?: string[] }> }
  | { type: "code"; code: string; language?: string }
  | { type: "svg"; svg: string };

export type DeckSlot = string | string[] | { blocks?: DeckBlock[]; text?: string };

export type DeckSlide = {
  index: number;
  layout: string;
  title: string;
  slots: Record<string, DeckSlot>;
  notes?: string;
  /** Set by generation when this slide could not be laid out well; cleared when the teacher changes it. */
  needsFix?: boolean;
  /** Stable slide id; element ids are `<id>:title`, `<id>:notes` and `<id>:slots.<name>`. */
  id?: string;
  /** The whole slide is locked: the AI does not change it. */
  locked?: boolean;
  /** Locked parts (`title`, `notes`, `slots.<name>`): the AI does not change them. */
  lockedParts?: string[];
};

export type SlideDeck = { deckTitle?: string; footer?: string; slides: DeckSlide[] };

export type DeckRevisionInput =
  | { operation: "edit"; index: number; slide: DeckSlide }
  | { operation: "rewrite"; index: number; instruction: string; part?: string }
  /** Puts the version the teacher chose from {@link getDeckCandidates} on slide `index`. */
  | { operation: "choose"; index: number; slide: DeckSlide; instruction: string }
  | { operation: "insert"; index: number; instruction: string; layout?: string }
  | { operation: "delete"; index: number }
  | { operation: "move"; index: number; toIndex: number }
  /** Applies a Patch.v1 (from a one-part version in {@link getDeckCandidates}) to slide `index`. */
  | { operation: "patch"; index: number; patch: SlidePatch; instruction?: string }
  /** Locks or unlocks a part of slide `index`, or the whole slide without `part`. */
  | { operation: "lock" | "unlock"; index: number; part?: string };

/** An element-level change in the report's Patch.v1 contract; the backend checks version, locks and hashes. */
export type SlidePatch = {
  schema_version: "Patch.v1";
  base_version: number;
  status: "apply" | "requires_unlock";
  operations: unknown[];
  proposed_operations: unknown[];
  blocked_ids: string[];
};

export type DeckRevisionResult = {
  artifacts: ArtifactSummary[];
  slideCount: number;
  warnings: string[];
};

/** The editable slide data behind a slides version (its PPTX or SVG pages). */
export async function getSlideDeck(artifactId: string) {
  const response = await httpRequest<SuccessEnvelope<SlideDeck>>(`/artifacts/${artifactId}/deck`);
  return response.data;
}

/** Applies one slide change and saves the result as a new slides version. */
export async function reviseSlideDeck(projectId: string, baseArtifactId: string, input: DeckRevisionInput) {
  if (isDemoMode) {
    throw new Error("Editing is unavailable in demo mode.");
  }
  const response = await httpRequest<SuccessEnvelope<DeckRevisionResult>>(
    `/projects/${projectId}/deck-revisions`,
    {
      method: "POST",
      ...toJsonBody({ baseArtifactId, ...input }),
    },
  );
  return response.data;
}

export async function getArtifactContent(artifactId: string) {
  if (isDemoMode) {
    const accessLink = await demoGetArtifactAccessLink(artifactId);
    const response = await fetch(accessLink.url);
    return response.blob();
  }

  const response = await httpFetch(`/artifacts/${artifactId}/content`);
  return response.blob();
}

export async function getPrimaryArtifact(generationJobId: string) {
  if (isDemoMode) {
    const artifacts = await demoListArtifacts("demo-project");
    const artifact = artifacts.items.find((item) => item.generationJobId === generationJobId) ?? artifacts.items[0];

    if (!artifact) {
      throw new Error("No demo artifact available");
    }

    return {
      artifactId: artifact.id,
      artifactType: artifact.artifactType,
      fileName: artifact.fileName,
      mimeType: artifact.mimeType,
      fileSize: artifact.fileSize,
      status: "READY",
      previewSupported: artifact.previewSupported,
    } satisfies PrimaryArtifact;
  }

  const response = await httpRequest<SuccessEnvelope<PrimaryArtifact>>(
    `/generation-jobs/${generationJobId}/primary-artifact`,
  );

  return response.data;
}

export async function getPrimaryArtifactAccessLink(generationJobId: string) {
  if (isDemoMode) {
    return demoGetArtifactAccessLink(generationJobId);
  }

  const response = await httpRequest<SuccessEnvelope<AccessLink>>(
    `/generation-jobs/${generationJobId}/primary-artifact/access-link`,
  );

  return response.data;
}

export async function downloadPrimaryArtifact(generationJobId: string) {
  if (isDemoMode) {
    const accessLink = await demoGetArtifactAccessLink(generationJobId);
    const response = await fetch(accessLink.url);
    return response.blob();
  }

  const response = await httpFetch(`/generation-jobs/${generationJobId}/primary-artifact/download`);
  return response.blob();
}

/**
 * Unsaved slide changes of a lesson; `pages` is the preview in the SVG pages format. With every
 * change undone (`changeCount` 0) only redo is left and `deck` / `pages` are null.
 */
export type DeckDraft = {
  baseArtifactId: string;
  changeCount: number;
  canUndo: boolean;
  canRedo: boolean;
  lastChange: string | null;
  nextRedo: string | null;
  deck: SlideDeck | null;
  pages: { pages: { index: number; svg: string }[] } | null;
  warnings: string[];
  updatedAt: string;
};

function draftPath(projectId: string, path = "") {
  return `/projects/${projectId}/deck-draft${path}`;
}

export async function getDeckDraft(projectId: string) {
  if (isDemoMode) {
    return null;
  }
  const response = await httpRequest<SuccessEnvelope<DeckDraft | null>>(draftPath(projectId));
  return response.data ?? null;
}

/** Applies one slide change to the lesson's draft (started from `baseArtifactId` when there is none). */
export async function changeDeckDraft(projectId: string, baseArtifactId: string, input: DeckRevisionInput) {
  if (isDemoMode) {
    throw new Error("Editing is unavailable in demo mode.");
  }
  const response = await httpRequest<SuccessEnvelope<DeckDraft>>(draftPath(projectId, "/changes"), {
    method: "POST",
    ...toJsonBody({ baseArtifactId, ...input }),
  });
  return response.data;
}

/** One AI-written version of a slide: the slide, its preview SVG and the ranking model's score (0–100). */
export type DeckCandidate = {
  slide: DeckSlide;
  svg: string | null;
  score: number | null;
  /** For a one-part change, the Patch.v1 that makes this version; choosing it applies the patch. */
  patch: SlidePatch | null;
};

/** Versions of one slide for an Ask AI request; `recommended` is the position of the AI's pick. */
export type DeckCandidates = {
  index: number;
  options: DeckCandidate[];
  recommended: number;
  warnings: string[];
};

/** Writes versions of slide `index` for the teacher to choose from; nothing changes until one is chosen. */
export async function getDeckCandidates(
  projectId: string,
  baseArtifactId: string,
  input: { index: number; instruction: string; part?: string },
) {
  if (isDemoMode) {
    throw new Error("Editing is unavailable in demo mode.");
  }
  const response = await httpRequest<SuccessEnvelope<DeckCandidates>>(`/projects/${projectId}/deck-candidates`, {
    method: "POST",
    ...toJsonBody({ baseArtifactId, operation: "rewrite", ...input }),
  });
  return response.data;
}

/** Takes back the last change (it can be redone). */
export async function undoDeckDraft(projectId: string) {
  const response = await httpRequest<SuccessEnvelope<DeckDraft>>(draftPath(projectId, "/undo"), { method: "POST" });
  return response.data;
}

/** Applies again the change undone last. */
export async function redoDeckDraft(projectId: string) {
  const response = await httpRequest<SuccessEnvelope<DeckDraft>>(draftPath(projectId, "/redo"), { method: "POST" });
  return response.data;
}

/** Saves the draft as a new slides version. */
export async function saveDeckDraft(projectId: string) {
  const response = await httpRequest<SuccessEnvelope<DeckRevisionResult>>(draftPath(projectId, "/save"), {
    method: "POST",
  });
  return response.data;
}

export async function discardDeckDraft(projectId: string) {
  await httpRequest<SuccessEnvelope<null>>(draftPath(projectId), { method: "DELETE" });
}

export type DeckSettings = { autoSave: boolean };

/** The teacher's slide-editing choices for this lesson. */
export async function getDeckSettings(projectId: string): Promise<DeckSettings> {
  if (isDemoMode) {
    return { autoSave: false };
  }
  const response = await httpRequest<SuccessEnvelope<DeckSettings>>(`/projects/${projectId}/deck-settings`);
  return response.data;
}

export async function saveDeckSettings(projectId: string, settings: DeckSettings) {
  const response = await httpRequest<SuccessEnvelope<DeckSettings>>(`/projects/${projectId}/deck-settings`, {
    method: "PUT",
    ...toJsonBody(settings),
  });
  return response.data;
}
