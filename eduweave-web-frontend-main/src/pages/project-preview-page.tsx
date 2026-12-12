import { useQueryClient } from "@tanstack/react-query";
import { AnimatePresence, LayoutGroup, m } from "motion/react";
import { useEffect, useMemo, useRef, useState } from "react";
import { Link, useParams } from "react-router-dom";

import { EmptyState } from "@/components/app/empty-state";
import { FeedbackBlock } from "@/components/app/feedback-block";
import { LoadingBlock } from "@/components/app/loading-block";
import { ewMotionSpring, ewPanelVariants } from "@/components/app/motion-presets";
import { PageHeader } from "@/components/app/page-header";
import { PageScaffold } from "@/components/app/page-scaffold";
import { StatusBadge } from "@/components/app/status-badge";
import { SurfaceCard } from "@/components/app/surface-card";
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";
import {
  buildArtifactPreviewCandidates,
  buildArtifactVersionGroups,
  buildOfficePreviewUrl,
  getArtifactTypeLabel,
  type ArtifactPreviewCandidate,
  type ArtifactPreviewMode,
} from "@/features/artifacts/artifact-utils";
import { SlideDeckEditor } from "@/features/artifacts/slide-deck-editor";
import { parseSvgSlidePages, SvgSlideDeck, type SvgSlidePage } from "@/features/artifacts/svg-slide-deck";
import {
  useArtifactAccessLinkMutation,
  useArtifactContentMutation,
  useProjectArtifactHistoryQuery,
  useSaveRevisionMutation,
  useVersionPreferencesQuery,
} from "@/features/artifacts/queries";
import { countLabel, formatDisplayDate, formatFileSize } from "@/lib/format";
import { getErrorMessage } from "@/services/api/api-error";
import { queryKeys } from "@/services/api/query-keys";
import type { DeckRevisionResult } from "@/services/api/artifacts-service";
import type { AccessLink, ArtifactSummary } from "@/services/api/types";

type EmbeddedPreviewState = {
  artifact: ArtifactSummary;
  mode: ArtifactPreviewMode;
  sourceUrl?: string;
  url?: string;
  srcDoc?: string;
  sandbox?: string;
  slides?: SvgSlidePage[];
  variant?: "default" | "svg-slides";
};

function renderInlinePreview(preview: EmbeddedPreviewState) {
  const { artifact, srcDoc, url, sandbox, variant, slides } = preview;

  if (variant === "svg-slides" && slides) {
    return <SvgSlideDeck pages={slides} title={artifact.fileName} />;
  }

  if (artifact.mimeType.startsWith("image/") && url) {
    return (
      <img
        alt={artifact.fileName}
        className="mx-auto max-h-[560px] rounded-xl object-contain"
        src={url}
      />
    );
  }

  if (artifact.mimeType.startsWith("audio/") && url) {
    return <audio className="w-full" controls src={url} />;
  }

  if (artifact.mimeType.startsWith("video/") && url) {
    return <video className="w-full rounded-xl" controls src={url} />;
  }

  return (
    <iframe
      className="block h-[560px] w-full rounded-xl border-0 bg-white"
      loading="lazy"
      sandbox={sandbox}
      src={url}
      srcDoc={srcDoc}
      title={artifact.fileName}
    />
  );
}

function buildOfficePreviewErrorMessage(accessLink: Pick<AccessLink, "provider" | "url">) {
  const provider = accessLink.provider?.trim().toLowerCase();

  try {
    const url = new URL(accessLink.url);

    if (
      url.hostname === "127.0.0.1" ||
      url.hostname === "0.0.0.0" ||
      url.hostname === "localhost"
    ) {
      return "Office online preview needs a public HTTP(S) file. This access link still points at a local address. Use a public OSS bucket or a public domain.";
    }
  } catch {
    return "Office online preview needs a public HTTP(S) file. This access link is not a valid URL. Check the public OSS settings.";
  }

  if (provider && provider !== "oss") {
    return "This file link is not a public OSS address, so Office online preview cannot fetch it. Switch to OSS and use a public endpoint or domain.";
  }

  return "Office online preview needs a public HTTP(S) file. Check that the OSS access link uses a public endpoint or domain.";
}

function openObjectUrl(objectUrl: string) {
  const link = document.createElement("a");
  link.href = objectUrl;
  link.rel = "noopener noreferrer";
  link.target = "_blank";
  document.body.append(link);
  link.click();
  link.remove();
}

function downloadObjectUrl(objectUrl: string, fileName: string) {
  const link = document.createElement("a");
  link.href = objectUrl;
  link.download = fileName;
  link.rel = "noopener noreferrer";
  document.body.append(link);
  link.click();
  link.remove();
}

function revokeObjectUrlLater(objectUrl: string, delayMs = 60_000) {
  window.setTimeout(() => URL.revokeObjectURL(objectUrl), delayMs);
}

export function ProjectPreviewPage() {
  const { projectId } = useParams();
  const resolvedProjectId = projectId && projectId !== "new" ? projectId : undefined;
  const isInvalidProjectRoute = !resolvedProjectId;
  const family = "COURSEWARE";
  const title = "Slides preview";
  const artifactsQuery = useProjectArtifactHistoryQuery(resolvedProjectId);
  const preferencesQuery = useVersionPreferencesQuery(resolvedProjectId);
  const queryClient = useQueryClient();
  const saveRevisionMutation = useSaveRevisionMutation();
  const [editorArtifactId, setEditorArtifactId] = useState<string | null>(null);
  const [editorText, setEditorText] = useState("");
  const editorArtifactIdRef = useRef<string | null>(null);
  const pendingPreviewArtifactIdRef = useRef<string | null>(null);
  const [slideIndex, setSlideIndex] = useState(0);
  const [deckNotice, setDeckNotice] = useState<string | null>(null);
  const openArtifactContentMutation = useArtifactContentMutation();
  const previewArtifactContentMutation = useArtifactContentMutation();
  const previewAccessLinkMutation = useArtifactAccessLinkMutation();
  const openArtifactContent = openArtifactContentMutation.mutateAsync;
  const previewArtifactContent = previewArtifactContentMutation.mutateAsync;
  const previewArtifactAccessLink = previewAccessLinkMutation.mutateAsync;
  const versionGroups = useMemo(
    () => buildArtifactVersionGroups(artifactsQuery.items ?? [], family),
    [artifactsQuery.items, family],
  );
  const [selectedGroupId, setSelectedGroupId] = useState<string | null>(null);
  const [embeddedPreview, setEmbeddedPreview] = useState<EmbeddedPreviewState | null>(null);
  const [embeddedPreviewError, setEmbeddedPreviewError] = useState<string | null>(null);
  const preferredArtifactId = preferencesQuery.isFetched
    ? (preferencesQuery.data?.find((item) => item.family === family)?.artifactId ?? null)
    : undefined;
  const selectedGroup =
    versionGroups.find((group) => group.id === selectedGroupId) ?? versionGroups[0] ?? null;
  const primaryArtifact = selectedGroup?.primaryArtifact ?? null;
  const previewCandidates = useMemo(
    () => buildArtifactPreviewCandidates(selectedGroup?.artifacts ?? []),
    [selectedGroup?.artifacts],
  );
  const activePreviewCandidate: ArtifactPreviewCandidate | null = embeddedPreview
    ? {
        artifact: embeddedPreview.artifact,
        mode: embeddedPreview.mode,
      }
    : (previewCandidates[0] ?? null);
  const latestGroup = versionGroups[0] ?? null;
  const isMainVersion =
    selectedGroup !== null &&
    preferredArtifactId !== undefined &&
    (preferredArtifactId
      ? selectedGroup.artifacts.some((artifact) => artifact.id === preferredArtifactId)
      : selectedGroup.id === latestGroup?.id);

  useEffect(() => {
    if (!resolvedProjectId) {
      setSelectedGroupId(null);
      return;
    }

    if (!preferencesQuery.isFetched) {
      return;
    }

    if (versionGroups.length === 0) {
      setSelectedGroupId(null);
      return;
    }

    const pendingPreviewId = pendingPreviewArtifactIdRef.current;
    const pendingGroup = pendingPreviewId
      ? versionGroups.find((group) =>
          group.artifacts.some((artifact) => artifact.id === pendingPreviewId),
        )
      : null;
    if (pendingGroup) {
      pendingPreviewArtifactIdRef.current = null;
      setSelectedGroupId(pendingGroup.id);
      return;
    }

    setSelectedGroupId((currentValue) => {
      if (currentValue && versionGroups.some((group) => group.id === currentValue)) {
        return currentValue;
      }

      const preferredGroup = preferredArtifactId
        ? versionGroups.find((group) =>
            group.artifacts.some((artifact) => artifact.id === preferredArtifactId),
          )
        : null;

      return preferredGroup?.id ?? versionGroups[0]?.id ?? null;
    });
  }, [preferencesQuery.isFetched, preferredArtifactId, resolvedProjectId, versionGroups]);

  useEffect(() => {
    let cancelled = false;
    let objectUrlToRevoke: string | null = null;

    async function loadEmbeddedPreview() {
      if (!resolvedProjectId) {
        setEmbeddedPreview(null);
        setEmbeddedPreviewError(null);
        return;
      }

      setEmbeddedPreviewError(null);
      setEmbeddedPreview(null);

      if (previewCandidates.length === 0) {
        return;
      }

      const editableCandidate = previewCandidates.find(
        (candidate) =>
          candidate.mode === "native" && candidate.artifact.artifactType === "COURSEWARE_HTML",
      );
      if (!editableCandidate && editorArtifactIdRef.current) {
        editorArtifactIdRef.current = null;
        setEditorArtifactId(null);
        setEditorText("");
      }

      let lastError: unknown = null;
      let lastOfficeErrorMessage: string | null = null;

      try {
        for (const previewCandidate of previewCandidates) {
          try {
            if (previewCandidate.mode === "native") {
              const blob = await previewArtifactContent(previewCandidate.artifact.id);
              if (previewCandidate.artifact.artifactType === "COURSEWARE_SVG_PAGES") {
                const slides = parseSvgSlidePages(await blob.text());
                if (slides.length === 0) {
                  throw new Error("The slide preview has no pages.");
                }
                if (cancelled) {
                  return;
                }
                setEmbeddedPreview({
                  artifact: previewCandidate.artifact,
                  mode: previewCandidate.mode,
                  slides,
                  variant: "svg-slides",
                });
                return;
              }
              const isEditableHtml = previewCandidate.artifact.artifactType === "COURSEWARE_HTML";
              const previewHtml = isEditableHtml ? await blob.text() : "";
              if (
                isEditableHtml &&
                editorArtifactIdRef.current !== previewCandidate.artifact.id
              ) {
                editorArtifactIdRef.current = previewCandidate.artifact.id;
                setEditorArtifactId(previewCandidate.artifact.id);
                setEditorText(previewHtml);
              }

              const previewUrl = URL.createObjectURL(blob);
              objectUrlToRevoke = previewUrl;
              if (cancelled) {
                return;
              }

              setEmbeddedPreview({
                artifact: previewCandidate.artifact,
                mode: previewCandidate.mode,
                sourceUrl: previewUrl,
                url: previewUrl,
                variant: "default",
              });
              return;
            }

            const accessLink = await previewArtifactAccessLink(previewCandidate.artifact.id);
            const previewUrl = buildOfficePreviewUrl(accessLink.url);

            if (!previewUrl) {
              lastOfficeErrorMessage = buildOfficePreviewErrorMessage(accessLink);
              continue;
            }

            if (!cancelled) {
              setEmbeddedPreview({
                artifact: previewCandidate.artifact,
                mode: previewCandidate.mode,
                sourceUrl: accessLink.url,
                url: previewUrl,
                variant: "default",
              });
            }
            return;
          } catch (error) {
            lastError = error;
          }
        }

        if (!cancelled) {
          setEmbeddedPreview(null);
          setEmbeddedPreviewError(
            lastOfficeErrorMessage ??
              getErrorMessage(lastError, "Preview is still preparing. Open the main file to view it."),
          );
        }
      } catch (error) {
        if (!cancelled) {
          setEmbeddedPreview(null);
          setEmbeddedPreviewError(
            getErrorMessage(error, "Preview is still preparing. Open the main file to view it."),
          );
        }
      }
    }

    void loadEmbeddedPreview();

    return () => {
      cancelled = true;
      if (objectUrlToRevoke) {
        URL.revokeObjectURL(objectUrlToRevoke);
      }
    };
  }, [previewArtifactAccessLink, previewArtifactContent, previewCandidates, resolvedProjectId]);

  async function handleOpenArtifact(artifact: ArtifactSummary) {
    const blob = await openArtifactContent(artifact.id);
    const objectUrl = URL.createObjectURL(blob);
    openObjectUrl(objectUrl);
    revokeObjectUrlLater(objectUrl);
  }

  async function handleDownloadArtifact(artifact: ArtifactSummary) {
    const blob = await openArtifactContent(artifact.id);
    const objectUrl = URL.createObjectURL(blob);
    downloadObjectUrl(objectUrl, artifact.fileName);
    revokeObjectUrlLater(objectUrl, 5_000);
  }

  async function handleDeckRevised(result: DeckRevisionResult, focus: number) {
    if (!resolvedProjectId) {
      return;
    }
    const pages = result.artifacts.find((item) => item.artifactType === "COURSEWARE_SVG_PAGES");
    pendingPreviewArtifactIdRef.current = pages?.id ?? result.artifacts[0]?.id ?? null;
    setSlideIndex(focus);
    await queryClient.invalidateQueries({ queryKey: queryKeys.artifacts(resolvedProjectId) });
    await queryClient.invalidateQueries({ queryKey: queryKeys.generationJobs(resolvedProjectId) });
    await queryClient.invalidateQueries({ queryKey: queryKeys.versionPreferences(resolvedProjectId) });
  }

  /** Shows the version that holds `artifactId`, loading older pages of the list when needed. */
  function handleOpenVersion(artifactId: string) {
    const group = versionGroups.find((item) => item.artifacts.some((artifact) => artifact.id === artifactId));
    if (group) {
      setSelectedGroupId(group.id);
      return;
    }
    pendingPreviewArtifactIdRef.current = artifactId;
    if (artifactsQuery.hasOlder) {
      artifactsQuery.loadOlder();
    }
  }

  async function handleSaveRevision() {
    if (!resolvedProjectId || !editorArtifactId || editorText.trim().length === 0) {
      return;
    }

    const saved = await saveRevisionMutation.mutateAsync({
      projectId: resolvedProjectId,
      sourceArtifactId: editorArtifactId,
      text: editorText,
    });
    const previewFile = saved.find((item) => item.artifactType === "COURSEWARE_HTML");
    if (previewFile) {
      pendingPreviewArtifactIdRef.current = previewFile.id;
    }
    await queryClient.invalidateQueries({ queryKey: queryKeys.artifacts(resolvedProjectId) });
    await queryClient.invalidateQueries({ queryKey: queryKeys.generationJobs(resolvedProjectId) });
    await queryClient.invalidateQueries({ queryKey: queryKeys.versionPreferences(resolvedProjectId) });
  }

  if (isInvalidProjectRoute) {
    return (
      <PageScaffold width="wide">
        <div className="ew-page-stack">
          <PageHeader
            action={
              <Button asChild size="sm" variant="outline">
                <Link to="/projects/new">Back to new lesson</Link>
              </Button>
            }
            title={title}
          />

          <FeedbackBlock
            description="Open this preview from a lesson workspace."
            title="Invalid preview path"
            tone="error"
          />
        </div>
      </PageScaffold>
    );
  }

  return (
    <PageScaffold width="wide">
      <div className="ew-page-stack">
        <PageHeader
          action={
            <div className="flex flex-wrap gap-2">
              <Button asChild size="sm" variant="outline">
                <Link to={`/projects/${resolvedProjectId}`}>Back to workspace</Link>
              </Button>
              <Button asChild size="sm" variant="ghost">
                <Link to={`/projects/${resolvedProjectId}/versions`}>Versions</Link>
              </Button>
            </div>
          }
          title={title}
        />

        <LayoutGroup>
          <m.div
            className="grid gap-5 xl:grid-cols-[260px_minmax(0,1fr)]"
            layout
            transition={ewMotionSpring}
          >
            <SurfaceCard title="Versions">
              <div className="ew-soft-strip">
                {`${countLabel(versionGroups.length, "version")}${artifactsQuery.hasOlder ? "+" : ""}`}
                {selectedGroup ? ` · viewing V${selectedGroup.versionNo}` : ""}
              </div>

              {artifactsQuery.isLoading ? <LoadingBlock label="Loading versions..." /> : null}

              {!artifactsQuery.isLoading ? (
                <div className="mt-4 space-y-3">
                  {versionGroups.map((group) => {
                    const isSelected = selectedGroup?.id === group.id;
                    const isGroupMainVersion =
                      preferredArtifactId !== undefined &&
                      (preferredArtifactId
                        ? group.artifacts.some((artifact) => artifact.id === preferredArtifactId)
                        : group.id === latestGroup?.id);

                    return (
                      <m.button
                        key={group.id}
                        className={
                          isSelected
                            ? "ew-selected-panel w-full p-3 text-left"
                            : "ew-list-panel w-full p-3 text-left"
                        }
                        layout
                        onClick={() => setSelectedGroupId(group.id)}
                        transition={ewMotionSpring}
                        type="button"
                        whileTap={{ scale: 0.992 }}
                      >
                        <div className="flex flex-wrap items-center gap-2">
                          <p className="text-sm font-medium tracking-tight">{`Version ${group.versionNo}`}</p>
                          {isGroupMainVersion ? (
                            <StatusBadge label="Main version" tone="neutral" />
                          ) : null}
                        </div>
                        <p className="mt-1 text-xs text-muted-foreground">
                          {group.exportArtifacts
                            .map((artifact) => getArtifactTypeLabel(artifact.artifactType))
                            .join(" / ")}
                        </p>
                        <p className="mt-2 text-xs text-muted-foreground">
                          {formatDisplayDate(group.createdAt)}
                        </p>
                      </m.button>
                    );
                  })}
                  {artifactsQuery.hasOlder ? (
                    <Button
                      className="w-full"
                      disabled={artifactsQuery.isLoadingOlder}
                      onClick={artifactsQuery.loadOlder}
                      size="sm"
                      type="button"
                      variant="outline"
                    >
                      {artifactsQuery.isLoadingOlder ? "Loading..." : "Show older versions"}
                    </Button>
                  ) : null}
                </div>
              ) : null}

              {!artifactsQuery.isLoading && versionGroups.length === 0 ? (
                <EmptyState
                  description="Versions appear here after generation finishes."
                  title="Content is preparing"
                />
              ) : null}
            </SurfaceCard>

            <SurfaceCard className="min-w-0" title="Current version">
              {artifactsQuery.isError ? (
                <FeedbackBlock
                  description={getErrorMessage(artifactsQuery.error)}
                  title="Could not load outputs"
                  tone="error"
                />
              ) : null}

              {openArtifactContentMutation.isError ? (
                <div className="mb-4">
                  <FeedbackBlock
                    description={getErrorMessage(openArtifactContentMutation.error)}
                    title="Could not open the file"
                    tone="error"
                  />
                </div>
              ) : null}

              <AnimatePresence initial={false} mode="wait">
                {selectedGroup ? (
                  <m.div
                    key={selectedGroup.id}
                    animate="show"
                    className="space-y-4"
                    exit="exit"
                    initial="hidden"
                    variants={ewPanelVariants}
                  >
                    <div className="flex flex-wrap items-center gap-2">
                      <StatusBadge label={`Version ${selectedGroup.versionNo}`} tone="info" />
                      {isMainVersion ? <StatusBadge label="Main version" tone="neutral" /> : null}
                      {activePreviewCandidate &&
                      activePreviewCandidate.artifact.id !== primaryArtifact?.id ? (
                        <StatusBadge
                          label={`Preview ${getArtifactTypeLabel(activePreviewCandidate.artifact.artifactType)}`}
                          tone="success"
                        />
                      ) : null}
                      {activePreviewCandidate?.mode === "office" ? (
                        <StatusBadge label="Office embed" tone="neutral" />
                      ) : null}
                    </div>

                    <div className="ew-soft-strip">
                      {[
                        countLabel(selectedGroup.exportArtifacts.length, "export file"),
                        `Total ${formatFileSize(selectedGroup.totalFileSize)}`,
                        `Generated ${formatDisplayDate(selectedGroup.createdAt)}`,
                        `Job ${selectedGroup.generationJobId}`,
                      ].join(" · ")}
                    </div>

                    <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
                      <div>
                        <h2 className="text-lg font-medium tracking-tight">
                          {selectedGroup.primaryArtifact.fileName}
                        </h2>
                        <p className="mt-1 text-sm text-muted-foreground">
                          {selectedGroup.exportArtifacts
                            .map((artifact) => getArtifactTypeLabel(artifact.artifactType))
                            .join(" / ")}
                        </p>
                      </div>

                      <div className="flex flex-wrap gap-2">
                        <Button
                          onClick={() => void handleOpenArtifact(selectedGroup.primaryArtifact)}
                          size="sm"
                          type="button"
                          variant="brand"
                        >
                          Open main file
                        </Button>
                        <Button
                          onClick={() => void handleDownloadArtifact(selectedGroup.primaryArtifact)}
                          size="sm"
                          type="button"
                          variant="outline"
                        >
                          {selectedGroup.primaryArtifact.artifactType === "COURSEWARE_PPTX"
                            ? "Download PPTX"
                            : "Download main file"}
                        </Button>
                        <Button asChild size="sm" type="button" variant="outline">
                          <Link to={`/projects/${resolvedProjectId}/versions`}>All versions</Link>
                        </Button>
                      </div>
                    </div>

                    <div className="flex flex-wrap gap-2">
                      {selectedGroup.exportArtifacts.map((artifact) => (
                        <Button
                          key={artifact.id}
                          onClick={() => void handleOpenArtifact(artifact)}
                          size="sm"
                          type="button"
                          variant={
                            artifact.id === selectedGroup.primaryArtifact.id ? "brand" : "outline"
                          }
                        >
                          {getArtifactTypeLabel(artifact.artifactType)}
                        </Button>
                      ))}
                    </div>

                    {embeddedPreview?.mode === "native" &&
                    embeddedPreview.artifact.id !== primaryArtifact?.id ? (
                      <div className="ew-note-panel">
                        This is the in-page preview. Open the main file with the button above.
                      </div>
                    ) : null}

                    {embeddedPreviewError ? (
                      <FeedbackBlock
                        description={embeddedPreviewError}
                        title="Preview interrupted"
                        tone="error"
                      />
                    ) : null}

                    <m.div className="ew-soft-block" layout transition={ewMotionSpring}>
                      {(previewArtifactContentMutation.isPending ||
                        previewAccessLinkMutation.isPending) &&
                      previewCandidates.length > 0 ? (
                        <LoadingBlock label="Loading preview..." />
                      ) : null}

                      {embeddedPreview?.variant === "svg-slides" && embeddedPreview.slides && resolvedProjectId ? (
                        <SlideDeckEditor
                          current={slideIndex}
                          notice={deckNotice}
                          onCurrentChange={(position) => {
                            setSlideIndex(position);
                            setDeckNotice(null);
                          }}
                          onNotice={setDeckNotice}
                          onOpenVersion={handleOpenVersion}
                          onRevised={handleDeckRevised}
                          pages={embeddedPreview.slides}
                          versionArtifactIds={selectedGroup?.artifacts.map((artifact) => artifact.id) ?? []}
                          pagesArtifact={embeddedPreview.artifact}
                          projectId={resolvedProjectId}
                          title={embeddedPreview.artifact.fileName}
                        />
                      ) : embeddedPreview ? (
                        renderInlinePreview(embeddedPreview)
                      ) : null}

                      {!embeddedPreview &&
                      !embeddedPreviewError &&
                      !previewArtifactContentMutation.isPending &&
                      !previewAccessLinkMutation.isPending ? (
                        <div className="ew-detail-panel flex min-h-48 items-center justify-center p-6 text-center text-sm leading-6 text-muted-foreground">
                          This version is ready. Open the main file to see the full content.
                        </div>
                      ) : null}
                    </m.div>

                    {editorArtifactId ? (
                      <div className="ew-soft-block space-y-3">
                        <label className="block space-y-2">
                          <span className="text-sm font-medium text-foreground">Edit this version</span>
                          <Textarea
                            className="min-h-40 bg-background"
                            onChange={(event) => setEditorText(event.target.value)}
                            value={editorText}
                          />
                        </label>
                        {saveRevisionMutation.isError ? (
                          <FeedbackBlock
                            description={getErrorMessage(saveRevisionMutation.error)}
                            title="Could not save this version"
                            tone="error"
                          />
                        ) : null}
                        <Button
                          disabled={saveRevisionMutation.isPending || editorText.trim().length === 0}
                          onClick={() => void handleSaveRevision()}
                          size="sm"
                          type="button"
                          variant="outline"
                        >
                          {saveRevisionMutation.isPending ? "Saving..." : "Save as new version"}
                        </Button>
                      </div>
                    ) : null}
                  </m.div>
                ) : null}
              </AnimatePresence>

              {versionGroups.length === 0 ? (
                <EmptyState
                  description="Slides appear here after slides generation finishes."
                  title={`${title} is preparing`}
                />
              ) : null}
            </SurfaceCard>
          </m.div>
        </LayoutGroup>
      </div>
    </PageScaffold>
  );
}
