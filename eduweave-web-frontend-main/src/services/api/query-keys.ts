export const queryKeys = {
  projects: ["projects"] as const,
  project: (projectId: string) => ["projects", projectId] as const,
  materials: (projectId: string) => ["projects", projectId, "materials"] as const,
  material: (materialId: string) => ["materials", materialId] as const,
  parseJobs: (projectId: string) => ["projects", projectId, "parse-jobs"] as const,
  parseJob: (parseJobId: string) => ["parse-jobs", parseJobId] as const,
  generationJobs: (projectId: string) => ["projects", projectId, "generation-jobs"] as const,
  generationJob: (generationJobId: string) => ["generation-jobs", generationJobId] as const,
  generationJobSources: (generationJobId: string) =>
    ["generation-jobs", generationJobId, "sources"] as const,
  generationJobArtifacts: (generationJobId: string) =>
    ["generation-jobs", generationJobId, "artifacts"] as const,
  artifacts: (projectId: string) => ["projects", projectId, "artifacts"] as const,
  versionPreferences: (projectId: string) => ["projects", projectId, "version-preferences"] as const,
  moodlePublication: (projectId: string) => ["projects", projectId, "moodle"] as const,
  artifact: (artifactId: string) => ["artifacts", artifactId] as const,
  fragments: (projectId: string, filterKey = "default") =>
    ["projects", projectId, "fragments", filterKey] as const,
  interactiveResources: (projectId: string) =>
    ["projects", projectId, "interactive-resources"] as const,
  interactiveResource: (resourceId: string) => ["interactive-resources", resourceId] as const,
  interactiveResourceFiles: (resourceId: string) =>
    ["interactive-resources", resourceId, "files"] as const,
  interactiveResourcePreviewConfig: (resourceId: string) =>
    ["interactive-resources", resourceId, "preview-config"] as const,
  transcriptionSessions: (projectId: string) =>
    ["projects", projectId, "transcription-sessions"] as const,
  transcriptionSession: (transcriptionSessionId: string) =>
    ["transcription-sessions", transcriptionSessionId] as const,
  transcriptionSegments: (transcriptionSessionId: string) =>
    ["transcription-sessions", transcriptionSessionId, "segments"] as const,
  organizations: ["organizations"] as const,
  organization: (organizationId: string) => ["organizations", organizationId] as const,
  organizationMembers: (organizationId: string) =>
    ["organizations", organizationId, "members"] as const,
  knowledgeBases: ["knowledge", "bases"] as const,
  knowledgeBase: (knowledgeId: string) => ["knowledge", knowledgeId] as const,
  systemCapabilities: ["system", "capabilities"] as const,
  systemHealth: ["system", "health"] as const,
  systemDiagnostics: (kind: string) => ["system", "diagnostics", kind] as const,
};
