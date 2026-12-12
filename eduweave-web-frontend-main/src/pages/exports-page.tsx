import { useQueries } from "@tanstack/react-query";
import { AnimatePresence, LayoutGroup, m } from "motion/react";
import { useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";

import { EmptyState } from "@/components/app/empty-state";
import { FeedbackBlock } from "@/components/app/feedback-block";
import { LoadingBlock } from "@/components/app/loading-block";
import {
  ewMotionSpring,
  ewPanelVariants,
  ewStaggerContainerVariants,
  ewStaggerItemVariants,
} from "@/components/app/motion-presets";
import { PageHeader } from "@/components/app/page-header";
import { PageScaffold } from "@/components/app/page-scaffold";
import { StatusBadge } from "@/components/app/status-badge";
import { SurfaceCard } from "@/components/app/surface-card";
import { Button } from "@/components/ui/button";
import { Select } from "@/components/ui/select";
import { useArtifactQuery, useArtifactAccessLinkMutation } from "@/features/artifacts/queries";
import { getArtifactTypeLabel, isInternalArtifact } from "@/features/artifacts/artifact-utils";
import { PublishToMoodle } from "@/features/moodle/publish-to-moodle";
import { buildRecentArtifacts } from "@/features/projects/project-dashboard";
import { useProjectsQuery } from "@/features/projects/queries";
import { countLabel, formatDisplayDate } from "@/lib/format";
import { getErrorMessage } from "@/services/api/api-error";
import { listProjectArtifacts } from "@/services/api/artifacts-service";
import { queryKeys } from "@/services/api/query-keys";


export function ExportsPage() {
  const projectsQuery = useProjectsQuery();
  const accessLinkMutation = useArtifactAccessLinkMutation();
  const [projectFilterId, setProjectFilterId] = useState("ALL");
  const [selectedArtifactId, setSelectedArtifactId] = useState<string | undefined>();
  const projects = projectsQuery.data?.items ?? [];
  const artifactQueries = useQueries({
    queries: projects.map((project) => ({
      queryKey: queryKeys.artifacts(project.id),
      queryFn: () => listProjectArtifacts(project.id),
      enabled: projects.length > 0,
    })),
  });
  const allArtifacts = buildRecentArtifacts(
    projects,
    artifactQueries.map((query) => query.data),
  );
  const filteredArtifacts = useMemo(
    () =>
      allArtifacts.filter((artifact) => {
        const matchesType =
          artifact.artifactType.startsWith("COURSEWARE_") && !isInternalArtifact(artifact.artifactType);
        const matchesProject =
          projectFilterId === "ALL" ? true : artifact.projectId === projectFilterId;
        return matchesType && matchesProject;
      }),
    [allArtifacts, projectFilterId],
  );
  const selectedArtifact =
    filteredArtifacts.find((artifact) => artifact.id === selectedArtifactId) ??
    filteredArtifacts[0] ??
    null;
  const selectedArtifactQuery = useArtifactQuery(selectedArtifact?.id);

  useEffect(() => {
    if (
      !selectedArtifactId ||
      !filteredArtifacts.some((artifact) => artifact.id === selectedArtifactId)
    ) {
      setSelectedArtifactId(filteredArtifacts[0]?.id);
    }
  }, [filteredArtifacts, selectedArtifactId]);

  async function handleOpenArtifact(artifactId: string) {
    const accessLink = await accessLinkMutation.mutateAsync(artifactId);
    window.open(accessLink.url, "_blank", "noopener,noreferrer");
  }

  return (
    <PageScaffold width="wide">
      <div className="ew-page-stack">
        <PageHeader
          action={
            <div className="grid gap-3 md:grid-cols-[180px_auto]">
              <label className="space-y-2">
                <span className="text-sm font-medium">Lesson</span>
                <Select
                  onChange={(event) => setProjectFilterId(event.target.value)}
                  value={projectFilterId}
                >
                  <option value="ALL">All lessons</option>
                  {projects.map((project) => (
                    <option key={project.id} value={project.id}>
                      {project.name}
                    </option>
                  ))}
                </Select>
              </label>

              <div className="flex items-end">
                <Button
                  onClick={() => setProjectFilterId("ALL")}
                  size="sm"
                  type="button"
                  variant="outline"
                >
                  Clear filters
                </Button>
              </div>
            </div>
          }
          title="Exports"
        />

        <m.div
          animate="show"
          className="grid gap-5 xl:grid-cols-[minmax(0,1fr)_300px]"
          initial="hidden"
          variants={ewStaggerContainerVariants}
        >
          <m.div variants={ewStaggerItemVariants}>
            <SurfaceCard title="Recent exports">
              <div className="ew-soft-strip mb-4">
                {`${countLabel(projects.length, "lesson")} · ${countLabel(filteredArtifacts.length, "export")}`}
              </div>

              {projectsQuery.isError ? (
                <FeedbackBlock
                  description={getErrorMessage(projectsQuery.error, "Could not load lessons")}
                  title="Could not load lessons"
                  tone="error"
                />
              ) : null}

              {artifactQueries.some((query) => query.isLoading) ? (
                <LoadingBlock label="Loading exports..." />
              ) : null}
              {artifactQueries.find((query) => query.isError)?.error ? (
                <FeedbackBlock
                  description={getErrorMessage(
                    artifactQueries.find((query) => query.isError)?.error,
                    "Could not load exports",
                  )}
                  title="Could not load exports"
                  tone="error"
                />
              ) : null}

              <LayoutGroup>
                <div className="space-y-3">
                  {filteredArtifacts.map((artifact) => (
                    <m.div
                      key={artifact.id}
                      className={
                        selectedArtifact?.id === artifact.id ? "ew-selected-panel" : "ew-list-panel"
                      }
                      layout
                      transition={ewMotionSpring}
                    >
                      <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
                        <div className="space-y-1">
                          <div className="flex flex-wrap items-center gap-2">
                            <p className="text-base font-medium tracking-tight">
                              {artifact.fileName}
                            </p>
                            <StatusBadge label="Slides" tone="neutral" />
                          </div>
                          <p className="text-sm text-muted-foreground">{artifact.projectName}</p>
                          <p className="text-xs text-muted-foreground">
                            {`Version ${artifact.versionNo} · ${formatDisplayDate(artifact.createdAt)}`}
                          </p>
                        </div>

                        <div className="flex flex-wrap gap-2">
                          <Button
                            onClick={() => setSelectedArtifactId(artifact.id)}
                            size="sm"
                            type="button"
                            variant={selectedArtifact?.id === artifact.id ? "brand" : "outline"}
                          >
                            View details
                          </Button>
                          <Button
                            onClick={() => void handleOpenArtifact(artifact.id)}
                            size="sm"
                            type="button"
                            variant="ghost"
                          >
                            Open export
                          </Button>
                          <Button asChild size="sm" type="button" variant="outline">
                            <Link to={`/projects/${artifact.projectId}/versions`}>View versions</Link>
                          </Button>
                        </div>
                      </div>
                    </m.div>
                  ))}
                </div>
              </LayoutGroup>

              {!artifactQueries.some((query) => query.isLoading) &&
              filteredArtifacts.length === 0 ? (
                <EmptyState description="No exports match these filters." title="No exports" />
              ) : null}
            </SurfaceCard>
          </m.div>

          <m.div variants={ewStaggerItemVariants}>
            <SurfaceCard title="Export details">
              {accessLinkMutation.isError ? (
                <FeedbackBlock
                  description={getErrorMessage(accessLinkMutation.error, "Could not open the export")}
                  title="Could not open the export"
                  tone="error"
                />
              ) : null}

              {selectedArtifactQuery.isLoading && selectedArtifact ? (
                <LoadingBlock label="Loading export details..." />
              ) : null}

              {selectedArtifactQuery.isError ? (
                <FeedbackBlock
                  description={getErrorMessage(selectedArtifactQuery.error, "Could not load export details")}
                  title="Could not load export details"
                  tone="error"
                />
              ) : null}

              <AnimatePresence initial={false} mode="wait">
                {selectedArtifact ? (
                  <m.div
                    key={selectedArtifact.id}
                    animate="show"
                    className="space-y-4"
                    exit="exit"
                    initial="hidden"
                    variants={ewPanelVariants}
                  >
                    <div className="space-y-1">
                      <h2 className="text-base font-medium tracking-tight">
                        {selectedArtifact.fileName}
                      </h2>
                      <p className="text-sm text-muted-foreground">
                        {selectedArtifact.projectName}
                      </p>
                    </div>

                    <div className="ew-detail-panel text-sm text-muted-foreground">
                      <p>Type: {getArtifactTypeLabel(selectedArtifact.artifactType)}</p>
                      <p className="mt-1">Version: V{selectedArtifact.versionNo}</p>
                      <p className="mt-1">Generation job: {selectedArtifact.generationJobId}</p>
                      <p className="mt-1">
                        Created: {formatDisplayDate(selectedArtifact.createdAt)}
                      </p>
                    </div>

                    {selectedArtifactQuery.data ? (
                      <div className="ew-detail-panel text-sm text-muted-foreground">
                        <p>
                          Preview:{" "}
                          {selectedArtifactQuery.data.previewSupported ? "Supported" : "Not supported"}
                        </p>
                        {selectedArtifactQuery.data.checksum ? (
                          <p className="mt-1 break-all">
                            Checksum: {selectedArtifactQuery.data.checksum}
                          </p>
                        ) : null}
                      </div>
                    ) : null}

                    <div className="flex flex-wrap gap-2">
                      <Button
                        onClick={() => void handleOpenArtifact(selectedArtifact.id)}
                        size="sm"
                        type="button"
                        variant="brand"
                      >
                        Open this export
                      </Button>
                      <Button asChild size="sm" type="button" variant="outline">
                        <Link to={`/projects/${selectedArtifact.projectId}/versions`}>
                          Versions
                        </Link>
                      </Button>
                    </div>
                    <PublishToMoodle projectId={selectedArtifact.projectId} />
                  </m.div>
                ) : (
                  <EmptyState
                    description="Select an export to see its details."
                    title="No export selected"
                  />
                )}
              </AnimatePresence>
            </SurfaceCard>
          </m.div>
        </m.div>
      </div>
    </PageScaffold>
  );
}
