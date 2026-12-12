import { AnimatePresence, LayoutGroup, m } from "motion/react";
import { useMemo, useState } from "react";
import { Link, useParams } from "react-router-dom";

import { EmptyState } from "@/components/app/empty-state";
import { FeedbackBlock } from "@/components/app/feedback-block";
import {
  ewCollapseVariants,
  ewMotionSpring,
  ewPanelVariants,
} from "@/components/app/motion-presets";
import { PageHeader } from "@/components/app/page-header";
import { PageScaffold } from "@/components/app/page-scaffold";
import { StatusBadge } from "@/components/app/status-badge";
import { SurfaceCard } from "@/components/app/surface-card";
import { Button } from "@/components/ui/button";
import {
  buildArtifactChangeSummary,
  buildArtifactVersionGroups,
  getArtifactPreviewMode,
  getArtifactGroupRoute,
  getArtifactTypeLabel,
  type ArtifactFamily,
  type ArtifactVersionGroup,
} from "@/features/artifacts/artifact-utils";
import {
  useArtifactAccessLinkMutation,
  useProjectArtifactHistoryQuery,
  useSetVersionPreferenceMutation,
  useVersionPreferencesQuery,
} from "@/features/artifacts/queries";
import { countLabel, formatDisplayDate, formatFileSize } from "@/lib/format";
import { getErrorMessage } from "@/services/api/api-error";
import type { VersionPreferenceFamily } from "@/services/api/types";

export function ProjectVersionsPage() {
  const { projectId } = useParams();
  const artifactsQuery = useProjectArtifactHistoryQuery(projectId);
  const preferencesQuery = useVersionPreferencesQuery(projectId);
  const accessLinkMutation = useArtifactAccessLinkMutation();
  const setVersionPreferenceMutation = useSetVersionPreferenceMutation();
  const [expandedVersionId, setExpandedVersionId] = useState<string | null>(null);
  const [versionActionMessage, setVersionActionMessage] = useState<string | null>(null);
  const [versionActionError, setVersionActionError] = useState<string | null>(null);
  const versionItems = useMemo(
    () =>
      buildArtifactVersionGroups(artifactsQuery.items ?? []).filter(
        (item) => item.family === "COURSEWARE",
      ),
    [artifactsQuery.items],
  );
  const latestItem = versionItems[0] ?? null;
  const latestThreeVersions = versionItems
    .slice(0, 3)
    .map((item) => `Slides V${item.versionNo}`)
    .join(" / ");

  async function handleOpenArtifact(artifactId: string) {
    const accessLink = await accessLinkMutation.mutateAsync(artifactId);
    window.open(accessLink.url, "_blank", "noopener,noreferrer");
  }

  function getPreviousGroup(currentGroup: ArtifactVersionGroup) {
    const currentFamilyItems = versionItems.filter((item) => item.family === currentGroup.family);
    const currentIndex = currentFamilyItems.findIndex((item) => item.id === currentGroup.id);
    return currentIndex >= 0 ? (currentFamilyItems[currentIndex + 1] ?? null) : null;
  }

  function preferredArtifactId(family: ArtifactFamily) {
    if (!preferencesQuery.isFetched) {
      return undefined;
    }

    return preferencesQuery.data?.find((item) => item.family === family)?.artifactId ?? null;
  }

  function isMainVersion(group: ArtifactVersionGroup) {
    const preferredId = preferredArtifactId(group.family);

    if (preferredId === undefined) {
      return false;
    }

    if (preferredId) {
      return group.artifacts.some((artifact) => artifact.id === preferredId);
    }

    return versionItems.filter((item) => item.family === group.family)[0]?.id === group.id;
  }

  function isPreferenceFamily(family: ArtifactFamily): family is VersionPreferenceFamily {
    return family === "COURSEWARE";
  }

  async function handleRollback(group: ArtifactVersionGroup) {
    if (!projectId || !isPreferenceFamily(group.family)) {
      return;
    }

    try {
      await setVersionPreferenceMutation.mutateAsync({
        projectId,
        family: group.family,
        artifactId: group.primaryArtifact.id,
      });
      setVersionActionError(null);
      setVersionActionMessage(
        `Slides main version is now V${group.versionNo}. Preview will show this version first.`,
      );
    } catch (error) {
      setVersionActionMessage(null);
      setVersionActionError(getErrorMessage(error));
    }
  }

  return (
    <PageScaffold width="wide">
      <div className="ew-page-stack">
        <PageHeader
          action={
            <div className="flex flex-wrap gap-2">
              <Button asChild size="sm" variant="outline">
                <Link to={`/projects/${projectId}`}>Back to workspace</Link>
              </Button>
              <Button asChild size="sm" variant="ghost">
                <Link to={`/projects/${projectId}/preview/ppt`}>Open preview</Link>
              </Button>
            </div>
          }
          title="Versions"
        />

        <SurfaceCard title="Version timeline">
          <div className="ew-soft-strip mb-4">
            {[
              countLabel(versionItems.length, "version"),
              latestThreeVersions || (latestItem ? `Latest V${latestItem.versionNo}` : "Waiting"),
            ].join(" · ")}
          </div>

          {artifactsQuery.isError ? (
            <FeedbackBlock
              description={getErrorMessage(artifactsQuery.error)}
              title="Could not load versions"
              tone="error"
            />
          ) : null}

          {accessLinkMutation.isError ? (
            <div className="mb-4">
              <FeedbackBlock
                description={getErrorMessage(accessLinkMutation.error)}
                title="Could not open this version"
                tone="error"
              />
            </div>
          ) : null}

          {versionActionError ? (
            <div className="mb-4">
              <FeedbackBlock
                description={versionActionError}
                title="Could not update the main version"
                tone="error"
              />
            </div>
          ) : null}

          {versionActionMessage ? (
            <div className="mb-4">
              <FeedbackBlock
                description={versionActionMessage}
                title="Main version updated"
                tone="success"
              />
            </div>
          ) : null}

          <LayoutGroup>
            <div className="space-y-4">
              {versionItems.map((group) => {
                const previousGroup = getPreviousGroup(group);
                const changeSummary = buildArtifactChangeSummary(group, previousGroup);
                const expanded = expandedVersionId === group.id;
                const groupIsMainVersion = isMainVersion(group);
                const previewMode = group.previewArtifact
                  ? getArtifactPreviewMode(group.previewArtifact)
                  : null;

                return (
                  <m.div
                    key={group.id}
                    className="grid gap-3 md:grid-cols-[88px_minmax(0,1fr)]"
                    layout
                    transition={ewMotionSpring}
                  >
                    <div className="flex items-start gap-3 md:flex-col md:gap-2">
                      <span className="inline-flex rounded-full bg-muted px-3 py-1 text-[11px] font-bold tracking-wide text-muted-foreground">
                        V{group.versionNo}
                      </span>
                      <p className="text-xs text-muted-foreground">
                        {formatDisplayDate(group.createdAt)}
                      </p>
                    </div>

                    <m.div
                      animate="show"
                      className="ew-list-panel"
                      initial="hidden"
                      layout
                      transition={ewMotionSpring}
                      variants={ewPanelVariants}
                    >
                      <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
                        <div className="space-y-2">
                          <div className="flex flex-wrap items-center gap-2">
                            <StatusBadge
                              label="Slides version"
                              tone="info"
                            />
                            {groupIsMainVersion ? (
                              <StatusBadge label="Main version" tone="neutral" />
                            ) : null}
                            {group.previewArtifact && previewMode ? (
                              <StatusBadge
                                label={`${previewMode === "office" ? "Office preview" : "In-page preview"} ${getArtifactTypeLabel(group.previewArtifact.artifactType)}`}
                                tone="neutral"
                              />
                            ) : null}
                          </div>
                          <h3 className="text-base font-medium tracking-tight">
                            {group.primaryArtifact.fileName}
                          </h3>
                          <p className="text-sm text-muted-foreground">
                            {[
                              countLabel(group.exportArtifacts.length, "export file"),
                              `Total ${formatFileSize(group.totalFileSize)}`,
                              `Job ${group.generationJobId}`,
                            ].join(" · ")}
                          </p>
                          <div className="flex flex-wrap gap-2">
                            {group.exportArtifacts.map((artifact) => (
                              <span
                                key={artifact.id}
                                className="rounded-full bg-background px-2.5 py-1 text-xs text-muted-foreground"
                              >
                                {getArtifactTypeLabel(artifact.artifactType)}
                              </span>
                            ))}
                          </div>
                          <div className="ew-note-panel">{changeSummary[0]}</div>
                        </div>

                        <div className="flex flex-wrap gap-2">
                          <Button
                            onClick={() => void handleOpenArtifact(group.primaryArtifact.id)}
                            size="sm"
                            type="button"
                            variant="brand"
                          >
                            Open main file
                          </Button>
                          <Button
                            onClick={() => setExpandedVersionId(expanded ? null : group.id)}
                            size="sm"
                            type="button"
                            variant="ghost"
                          >
                            {expanded ? "Hide changes" : "View changes"}
                          </Button>
                          <Button
                            disabled={groupIsMainVersion}
                            onClick={() => handleRollback(group)}
                            size="sm"
                            type="button"
                            variant={groupIsMainVersion ? "outline" : "brand"}
                          >
                            {groupIsMainVersion ? "Current main version" : "Make this the main version"}
                          </Button>
                          <Button asChild size="sm" type="button" variant="ghost">
                            <Link
                              to={`/projects/${projectId}/preview/${getArtifactGroupRoute(group)}`}
                            >
                              Open preview
                            </Link>
                          </Button>
                        </div>
                      </div>

                      <AnimatePresence initial={false}>
                        {expanded ? (
                          <m.div
                            animate="show"
                            className="ew-detail-panel mt-4 space-y-4"
                            exit="exit"
                            initial="hidden"
                            layout
                            transition={ewMotionSpring}
                            variants={ewCollapseVariants}
                          >
                            <div className="grid gap-3 md:grid-cols-2">
                              <div className="ew-soft-block">
                                <p className="text-xs font-medium text-muted-foreground">
                                  This version
                                </p>
                                <p className="mt-2 text-sm leading-6">
                                  {group.exportArtifacts
                                    .map((artifact) => getArtifactTypeLabel(artifact.artifactType))
                                    .join(" / ")}
                                </p>
                                <p className="mt-2 text-sm text-muted-foreground">
                                  {`Total ${formatFileSize(group.totalFileSize)} · ${formatDisplayDate(group.createdAt)}`}
                                </p>
                              </div>

                              <div className="ew-soft-block">
                                <p className="text-xs font-medium text-muted-foreground">
                                  Previous version
                                </p>
                                {previousGroup ? (
                                  <>
                                    <p className="mt-2 text-sm leading-6">
                                      {previousGroup.exportArtifacts
                                        .map((artifact) =>
                                          getArtifactTypeLabel(artifact.artifactType),
                                        )
                                        .join(" / ")}
                                    </p>
                                    <p className="mt-2 text-sm text-muted-foreground">
                                      {`Total ${formatFileSize(previousGroup.totalFileSize)} · ${formatDisplayDate(previousGroup.createdAt)}`}
                                    </p>
                                  </>
                                ) : (
                                  <p className="mt-2 text-sm text-muted-foreground">
                                    This version has no previous version to compare.
                                  </p>
                                )}
                              </div>
                            </div>

                            <div className="space-y-2">
                              {changeSummary.map((summaryItem) => (
                                <div
                                  key={summaryItem}
                                  className="ew-soft-block text-sm text-muted-foreground"
                                >
                                  {summaryItem}
                                </div>
                              ))}
                            </div>

                            <div className="flex flex-wrap gap-2">
                              {group.exportArtifacts.map((artifact) => (
                                <Button
                                  key={artifact.id}
                                  onClick={() => void handleOpenArtifact(artifact.id)}
                                  size="sm"
                                  type="button"
                                  variant={
                                    artifact.id === group.primaryArtifact.id ? "brand" : "outline"
                                  }
                                >
                                  Open {getArtifactTypeLabel(artifact.artifactType)}
                                </Button>
                              ))}
                            </div>
                          </m.div>
                        ) : null}
                      </AnimatePresence>
                    </m.div>
                  </m.div>
                );
              })}
            </div>
          </LayoutGroup>

          {artifactsQuery.hasOlder ? (
            <div className="mt-4 flex justify-center">
              <Button
                disabled={artifactsQuery.isLoadingOlder}
                onClick={artifactsQuery.loadOlder}
                size="sm"
                type="button"
                variant="outline"
              >
                {artifactsQuery.isLoadingOlder ? "Loading..." : "Show older versions"}
              </Button>
            </div>
          ) : null}

          {artifactsQuery.items && versionItems.length === 0 && !artifactsQuery.hasOlder ? (
            <EmptyState
              description="This lesson has no slides versions yet. Generate one from the workspace."
              title="No versions yet"
            />
          ) : null}
        </SurfaceCard>
      </div>
    </PageScaffold>
  );
}
