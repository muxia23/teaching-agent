import type { ArtifactFamily } from "@/features/artifacts/artifact-utils";

const versionStateStorageKey = "eduweave.artifact.version-state";

type VersionStateRecord = Record<string, Partial<Record<ArtifactFamily, string>>>;

function isBrowser() {
  return typeof window !== "undefined";
}

function readVersionState() {
  if (!isBrowser()) {
    return {};
  }

  const rawValue = window.localStorage.getItem(versionStateStorageKey);

  if (!rawValue) {
    return {};
  }

  try {
    return JSON.parse(rawValue) as VersionStateRecord;
  } catch {
    return {};
  }
}

function saveVersionState(nextState: VersionStateRecord) {
  if (!isBrowser()) {
    return;
  }

  window.localStorage.setItem(versionStateStorageKey, JSON.stringify(nextState));
}

export function getPreferredArtifactId(projectId: string, family: ArtifactFamily) {
  return readVersionState()[projectId]?.[family] ?? null;
}

export function setPreferredArtifactId(
  projectId: string,
  family: ArtifactFamily,
  artifactId: string,
) {
  const currentState = readVersionState();
  const currentProjectState = currentState[projectId] ?? {};

  currentState[projectId] = {
    ...currentProjectState,
    [family]: artifactId,
  };

  saveVersionState(currentState);
  return artifactId;
}
