import { m } from "motion/react";
import { useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";

import { EmptyState } from "@/components/app/empty-state";
import { FeedbackBlock } from "@/components/app/feedback-block";
import { LoadingBlock } from "@/components/app/loading-block";
import { ewStaggerContainerVariants, ewStaggerItemVariants } from "@/components/app/motion-presets";
import { PageHeader } from "@/components/app/page-header";
import { PageScaffold } from "@/components/app/page-scaffold";
import { StatusBadge } from "@/components/app/status-badge";
import { SurfaceCard } from "@/components/app/surface-card";
import { Button } from "@/components/ui/button";
import { getBoundProjectIds } from "@/features/knowledge/knowledge-binding";
import { getKnowledgeUpdatedLabel } from "@/features/knowledge/knowledge-data";
import {
  useKnowledgeBaseDetailQuery,
  useToggleKnowledgeBindingMutation,
} from "@/features/knowledge/queries";
import { useProjectsQuery } from "@/features/projects/queries";
import { countLabel, formatFileSize } from "@/lib/format";

export function KnowledgeDetailPage() {
  const { knowledgeId } = useParams();
  const projectsQuery = useProjectsQuery();
  const knowledgeBaseQuery = useKnowledgeBaseDetailQuery(knowledgeId);
  const toggleBindingMutation = useToggleKnowledgeBindingMutation();
  const [boundProjectIds, setBoundProjectIds] = useState<string[]>([]);
  const knowledgeBase = knowledgeBaseQuery.data;

  function getListItemKey(value: string, index: number) {
    return `${value}-${index}`;
  }

  useEffect(() => {
    if (!knowledgeId) {
      return;
    }

    setBoundProjectIds(getBoundProjectIds(knowledgeId));
  }, [knowledgeId]);

  if (knowledgeBaseQuery.isLoading) {
    return <LoadingBlock label="Loading course library..." />;
  }

  if (knowledgeBaseQuery.isError || !knowledgeBase) {
    return (
      <FeedbackBlock
        description="This library entry was not found, or the details failed to load."
        title="Library not found"
        tone="error"
      />
    );
  }

  return (
    <PageScaffold width="wide">
      <div className="ew-page-stack">
        <PageHeader
          action={
            <Button asChild size="sm" variant="outline">
              <Link to="/knowledge">Back to course library</Link>
            </Button>
          }
          title={knowledgeBase.title}
        />

        <m.div
          animate="show"
          className="grid gap-5 xl:grid-cols-[320px_minmax(0,1fr)]"
          initial="hidden"
          variants={ewStaggerContainerVariants}
        >
          <m.div className="space-y-4" variants={ewStaggerItemVariants}>
            <SurfaceCard title="Library details">
              <div className="ew-note-panel">{knowledgeBase.description}</div>

              <div className="flex flex-wrap items-center gap-2">
                {knowledgeBase.tags.map((tag, index) => (
                  <StatusBadge key={getListItemKey(tag, index)} label={tag} tone="neutral" />
                ))}
                <StatusBadge
                  label={getKnowledgeUpdatedLabel(knowledgeBase.updatedAt)}
                  tone="info"
                />
              </div>

              <m.div className="mt-4 space-y-3 text-sm" layout>
                {[
                  ["Materials", `${knowledgeBase.fileCount}`],
                  ["Passages", `${knowledgeBase.fragmentCount}`],
                  ["Source lesson", knowledgeBase.sourceProjectId ?? "Demo Knowledge"],
                ].map(([label, value]) => (
                  <m.div
                    key={label}
                    className="ew-list-panel flex items-center justify-between gap-4 px-3 py-2.5"
                    layout
                  >
                    <span className="text-muted-foreground">{label}</span>
                    <span className="text-right text-foreground">{value}</span>
                  </m.div>
                ))}
              </m.div>
            </SurfaceCard>

            <SurfaceCard title="Linked lessons">
              {projectsQuery.isLoading ? <LoadingBlock label="Loading lessons..." /> : null}

              <div className="space-y-3">
                {projectsQuery.data?.items.map((project, index) => {
                  const isSourceProject = knowledgeBase.sourceProjectId === project.id;
                  const isBound = boundProjectIds.includes(project.id);

                  return (
                    <m.div key={getListItemKey(project.id, index)} className="ew-list-panel" layout>
                      <div className="flex items-start justify-between gap-3">
                        <div>
                          <p className="text-sm font-medium tracking-tight">{project.name}</p>
                          <p className="mt-1 text-xs text-muted-foreground">
                            {[project.subject, project.gradeLevel, project.chapterTitle]
                              .filter(Boolean)
                              .join(" · ")}
                          </p>
                        </div>
                        <Button
                          disabled={isSourceProject || toggleBindingMutation.isPending}
                          onClick={() => {
                            if (!knowledgeId || isSourceProject) {
                              return;
                            }

                            void toggleBindingMutation
                              .mutateAsync({
                                knowledgeId,
                                projectId: project.id,
                              })
                              .then((nextBindings) => setBoundProjectIds(nextBindings));
                          }}
                          size="sm"
                          type="button"
                          variant={isBound ? "brand" : "outline"}
                        >
                          {isSourceProject ? "Source lesson" : isBound ? "Linked" : "Link lesson"}
                        </Button>
                      </div>
                    </m.div>
                  );
                })}
              </div>

              {projectsQuery.data?.items.length === 0 ? (
                <div className="mt-4">
                  <EmptyState
                    description="No lessons yet. Create a lesson before linking."
                    title="No lessons"
                  />
                </div>
              ) : null}
            </SurfaceCard>
          </m.div>

          <m.div className="space-y-4" variants={ewStaggerItemVariants}>
            <SurfaceCard title="Files">
              <div className="ew-soft-strip mb-4">{countLabel(knowledgeBase.files.length, "file")}</div>
              <div className="space-y-3">
                {knowledgeBase.files.map((file, index) => (
                  <m.div key={getListItemKey(file.id, index)} className="ew-list-panel" layout>
                    <div className="flex items-start justify-between gap-3">
                      <div>
                        <p className="text-sm font-medium tracking-tight">{file.title}</p>
                        <p className="mt-1 text-xs text-muted-foreground">
                          {[file.fileType, formatFileSize(file.fileSize), file.originalFileName]
                            .filter(Boolean)
                            .join(" · ")}
                        </p>
                      </div>
                      <StatusBadge label={file.parseStatus} tone="neutral" />
                    </div>
                  </m.div>
                ))}
              </div>

              {knowledgeBase.files.length === 0 ? (
                <div className="mt-4">
                  <EmptyState
                    description="This library has no files to show yet."
                    title="No materials"
                  />
                </div>
              ) : null}
            </SurfaceCard>

            <SurfaceCard title="Passages">
              <div className="ew-soft-strip mb-4">
                {knowledgeBase.fragments.length === knowledgeBase.fragmentCount
                  ? countLabel(knowledgeBase.fragmentCount, "passage")
                  : `Showing ${knowledgeBase.fragments.length} of ${countLabel(knowledgeBase.fragmentCount, "passage")}`}
              </div>
              <div className="space-y-3">
                {knowledgeBase.fragments.map((fragment, index) => (
                  <m.div key={getListItemKey(fragment.id, index)} className="ew-list-panel" layout>
                    <div className="flex flex-wrap items-center gap-2">
                      <StatusBadge label={fragment.fragmentType} tone="neutral" />
                      {fragment.materialTitle ? (
                        <StatusBadge label={fragment.materialTitle} tone="info" />
                      ) : null}
                    </div>
                    <p className="mt-3 text-sm leading-6">{fragment.snippet}</p>
                    <p className="mt-2 text-xs text-muted-foreground">
                      {fragment.anchor.locationLabel}
                    </p>
                  </m.div>
                ))}
              </div>

              {knowledgeBase.fragments.length === 0 ? (
                <div className="mt-4">
                  <EmptyState
                    description="No parsed passages yet. Upload or parse materials from a lesson first."
                    title="No passages"
                  />
                </div>
              ) : null}
            </SurfaceCard>
          </m.div>
        </m.div>
      </div>
    </PageScaffold>
  );
}
