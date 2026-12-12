import { m } from "motion/react";
import { useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";

import { EmptyState } from "@/components/app/empty-state";
import { FeedbackBlock } from "@/components/app/feedback-block";
import { LoadingBlock } from "@/components/app/loading-block";
import { ewStaggerContainerVariants, ewStaggerItemVariants } from "@/components/app/motion-presets";
import { PageScaffold, PageSplitLayout } from "@/components/app/page-scaffold";
import { SurfaceCard } from "@/components/app/surface-card";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { Input } from "@/components/ui/input";
import { ProjectCard, ProjectCreateCard } from "@/components/ui/project-card";
import { SegmentedTabButton, SegmentedTabs } from "@/components/ui/segmented-tabs";
import { Select } from "@/components/ui/select";
import {
  buildProjectSummary,
  filterProjects,
  groupProjectsByStatus,
  sortProjects,
  type ProjectSortKey,
  type ProjectStatusFilter,
} from "@/features/projects/project-dashboard";
import {
  useBulkDeleteProjectsMutation,
  useBulkUpdateProjectsMutation,
  useDeleteProjectMutation,
  useProjectsQuery,
} from "@/features/projects/queries";
import { countLabel, formatChineseDate } from "@/lib/format";
import { getErrorMessage } from "@/services/api/api-error";
import type { Project } from "@/services/api/types";

function getProjectStatusLabel(status: Project["status"]) {
  if (status === "ACTIVE") {
    return "Active";
  }

  if (status === "DRAFT") {
    return "Draft";
  }

  return "Archived";
}

function canDeleteProject(project: Project) {
  return project.accessLevel == null || project.accessLevel !== "VIEWER";
}

export function ProjectsPage() {
  const projectsQuery = useProjectsQuery();
  const bulkDeleteProjectsMutation = useBulkDeleteProjectsMutation();
  const bulkUpdateProjectsMutation = useBulkUpdateProjectsMutation();
  const deleteProjectMutation = useDeleteProjectMutation();
  const [keyword, setKeyword] = useState("");
  const [statusFilter, setStatusFilter] = useState<ProjectStatusFilter>("ALL");
  const [sortKey, setSortKey] = useState<ProjectSortKey>("UPDATED_DESC");
  const [selectedProjectIds, setSelectedProjectIds] = useState<string[]>([]);
  const [deletingProjectId, setDeletingProjectId] = useState<string | null>(null);
  const [actionMessage, setActionMessage] = useState<string | null>(null);
  const allProjects = projectsQuery.data?.items ?? [];
  const summary = useMemo(() => buildProjectSummary(allProjects), [allProjects]);
  const sortedProjects = useMemo(() => sortProjects(allProjects, sortKey), [allProjects, sortKey]);
  const filteredProjects = useMemo(
    () => filterProjects(sortedProjects, keyword, statusFilter),
    [keyword, sortedProjects, statusFilter],
  );
  const groupedProjects = useMemo(() => {
    if (statusFilter === "ALL") {
      return groupProjectsByStatus(filteredProjects);
    }

    return filteredProjects.length > 0
      ? [
          {
            status: statusFilter,
            label: getProjectStatusLabel(statusFilter),
            items: filteredProjects,
          },
        ]
      : [];
  }, [filteredProjects, statusFilter]);
  const selectedProjects = filteredProjects.filter((project) =>
    selectedProjectIds.includes(project.id),
  );
  const visibleProjectIds = filteredProjects.map((project) => project.id);
  const allVisibleSelected =
    visibleProjectIds.length > 0 &&
    visibleProjectIds.every((projectId) => selectedProjectIds.includes(projectId));
  const canArchive = selectedProjects.some((project) => project.status !== "ARCHIVED");
  const canActivate = selectedProjects.some((project) => project.status !== "ACTIVE");
  const deletableSelectedProjects = selectedProjects.filter(canDeleteProject);
  const canBulkDelete = deletableSelectedProjects.length > 0;
  const nonDeletableSelectedCount = selectedProjects.length - deletableSelectedProjects.length;

  useEffect(() => {
    setSelectedProjectIds((currentValue) =>
      currentValue.filter((projectId) => allProjects.some((project) => project.id === projectId)),
    );
  }, [allProjects]);

  async function handleBulkStatusChange(status: Project["status"]) {
    if (selectedProjects.length === 0) {
      return;
    }

    bulkDeleteProjectsMutation.reset();
    deleteProjectMutation.reset();
    setActionMessage(null);

    try {
      await bulkUpdateProjectsMutation.mutateAsync(
        selectedProjects.map((project) => ({
          projectId: project.id,
          data: { status },
        })),
      );

      setSelectedProjectIds([]);
      setActionMessage(
        status === "ARCHIVED"
          ? `Archived ${countLabel(selectedProjects.length, "lesson")}.`
          : `Marked ${countLabel(selectedProjects.length, "lesson")} as active.`,
      );
    } catch {
      // React Query error state is rendered by the page.
    }
  }

  function handleToggleProject(projectId: string) {
    setSelectedProjectIds((currentValue) =>
      currentValue.includes(projectId)
        ? currentValue.filter((currentId) => currentId !== projectId)
        : [...currentValue, projectId],
    );
  }

  function handleToggleAllVisible(checked: boolean) {
    if (!checked) {
      setSelectedProjectIds((currentValue) =>
        currentValue.filter((projectId) => !visibleProjectIds.includes(projectId)),
      );
      return;
    }

    setSelectedProjectIds((currentValue) =>
      Array.from(new Set([...currentValue, ...visibleProjectIds])),
    );
  }

  async function handleBulkDeleteProjects() {
    if (deletableSelectedProjects.length === 0) {
      return;
    }

    const confirmMessage =
      nonDeletableSelectedCount > 0
        ? `${countLabel(selectedProjects.length, "lesson")} ${selectedProjects.length === 1 ? "is" : "are"} selected. ${countLabel(deletableSelectedProjects.length, "lesson")} can be deleted and ${nonDeletableSelectedCount} cannot. Delete the lessons you can?`
        : `Delete the ${countLabel(deletableSelectedProjects.length, "selected lesson", "selected lessons")}? This cannot be undone.`;

    if (!window.confirm(confirmMessage)) {
      return;
    }

    bulkUpdateProjectsMutation.reset();
    deleteProjectMutation.reset();
    bulkDeleteProjectsMutation.reset();
    setActionMessage(null);

    try {
      const deletedProjectIds = deletableSelectedProjects.map((project) => project.id);
      await bulkDeleteProjectsMutation.mutateAsync(deletedProjectIds);
      setSelectedProjectIds((currentValue) =>
        currentValue.filter((projectId) => !deletedProjectIds.includes(projectId)),
      );
      setActionMessage(
        nonDeletableSelectedCount > 0
          ? `Deleted ${countLabel(deletableSelectedProjects.length, "lesson")}. ${countLabel(nonDeletableSelectedCount, "lesson")} could not be deleted.`
          : `Deleted ${countLabel(deletableSelectedProjects.length, "lesson")}.`,
      );
    } catch {
      // React Query error state is rendered by the page.
    }
  }

  async function handleDeleteProject(project: Project) {
    if (!window.confirm(`Delete lesson "${project.name}"? This cannot be undone.`)) {
      return;
    }

    bulkUpdateProjectsMutation.reset();
    bulkDeleteProjectsMutation.reset();
    deleteProjectMutation.reset();
    setActionMessage(null);
    setDeletingProjectId(project.id);

    try {
      await deleteProjectMutation.mutateAsync(project.id);
      setSelectedProjectIds((currentValue) =>
        currentValue.filter((projectId) => projectId !== project.id),
      );
      setActionMessage(`Deleted lesson "${project.name}".`);
    } catch {
      // React Query error state is rendered by the page.
    } finally {
      setDeletingProjectId(null);
    }
  }

  return (
    <PageScaffold density="relaxed">
      <PageSplitLayout
        className="xl:grid-cols-[220px_minmax(0,560px)]"
        leading={
          <div className="pt-1">
            <h1 className="text-[48px] font-bold leading-none tracking-[-0.05em] text-foreground">
              My lessons
            </h1>
          </div>
        }
        trailing={
          <m.div
            animate="show"
            className="w-full max-w-[560px] space-y-4"
            initial="hidden"
            variants={ewStaggerContainerVariants}
          >
            <m.div variants={ewStaggerItemVariants}>
              <SurfaceCard title="Filter lessons">
                <div className="space-y-4">
                  <div className="ew-soft-strip">
                    {[
                      countLabel(summary.total, "lesson"),
                      `Active ${summary.active}`,
                      `Draft ${summary.draft}`,
                      `Archived ${summary.archived}`,
                    ].join(" · ")}
                  </div>

                  <label className="space-y-2">
                    <span className="text-sm font-medium">Search lessons</span>
                    <Input
                      onChange={(event) => setKeyword(event.target.value)}
                      placeholder="Search by lesson, subject, chapter, or tag"
                      value={keyword}
                    />
                  </label>

                  <div className="space-y-2">
                    <span className="text-sm font-medium">Status</span>
                    <SegmentedTabs className="w-full justify-start overflow-x-auto">
                      {(
                        [
                          { label: "All", value: "ALL" },
                          { label: "Active", value: "ACTIVE" },
                          { label: "Draft", value: "DRAFT" },
                          { label: "Archived", value: "ARCHIVED" },
                        ] as const
                      ).map((item) => (
                        <SegmentedTabButton
                          key={item.value}
                          active={statusFilter === item.value}
                          label={item.label}
                          onClick={() => setStatusFilter(item.value)}
                        />
                      ))}
                    </SegmentedTabs>
                  </div>

                  <label className="space-y-2">
                    <span className="text-sm font-medium">Sort</span>
                    <Select
                      onChange={(event) => setSortKey(event.target.value as ProjectSortKey)}
                      value={sortKey}
                    >
                      <option value="UPDATED_DESC">Recently updated</option>
                      <option value="CREATED_DESC">Recently created</option>
                      <option value="NAME_ASC">Name</option>
                    </Select>
                  </label>

                  <div className="flex flex-wrap gap-3 pt-2 md:pt-3">
                    <Button
                      disabled={
                        keyword.length === 0 && statusFilter === "ALL" && sortKey === "UPDATED_DESC"
                      }
                      onClick={() => {
                        setKeyword("");
                        setStatusFilter("ALL");
                        setSortKey("UPDATED_DESC");
                      }}
                      size="sm"
                      type="button"
                      variant="outline"
                    >
                      Reset filters
                    </Button>
                    <Button asChild size="sm" variant="brand">
                      <Link to="/projects/new">New lesson</Link>
                    </Button>
                  </div>
                </div>
              </SurfaceCard>
            </m.div>

            {actionMessage ? (
              <FeedbackBlock description={actionMessage} title="Done" tone="success" />
            ) : null}

            {bulkUpdateProjectsMutation.isError ? (
              <FeedbackBlock
                description={getErrorMessage(bulkUpdateProjectsMutation.error, "Could not update lesson status")}
                title="Bulk action failed"
                tone="error"
              />
            ) : null}

            {bulkDeleteProjectsMutation.isError ? (
              <FeedbackBlock
                description={getErrorMessage(bulkDeleteProjectsMutation.error, "Could not delete the selected lessons")}
                title="Bulk delete failed"
                tone="error"
              />
            ) : null}

            {deleteProjectMutation.isError ? (
              <FeedbackBlock
                description={getErrorMessage(deleteProjectMutation.error, "Could not delete the lesson")}
                title="Delete failed"
                tone="error"
              />
            ) : null}

            {!projectsQuery.isLoading && filteredProjects.length > 0 ? (
              <m.div variants={ewStaggerItemVariants}>
                <SurfaceCard
                  action={
                    <div className="flex items-center gap-2 text-xs text-muted-foreground">
                      <Checkbox
                        aria-label="Select all filtered lessons"
                        checked={allVisibleSelected}
                        onCheckedChange={(checked) => handleToggleAllVisible(checked === true)}
                      />
                      <span>{selectedProjects.length} selected</span>
                    </div>
                  }
                  title="Bulk actions"
                >
                  <div className="flex flex-wrap gap-2">
                    <Button
                      disabled={
                        !canArchive ||
                        bulkUpdateProjectsMutation.isPending ||
                        bulkDeleteProjectsMutation.isPending
                      }
                      onClick={() => void handleBulkStatusChange("ARCHIVED")}
                      size="sm"
                      type="button"
                      variant="destructive"
                    >
                      Archive selected
                    </Button>
                    <Button
                      disabled={
                        !canActivate ||
                        bulkUpdateProjectsMutation.isPending ||
                        bulkDeleteProjectsMutation.isPending
                      }
                      onClick={() => void handleBulkStatusChange("ACTIVE")}
                      size="sm"
                      type="button"
                      variant="outline"
                    >
                      Mark as active
                    </Button>
                    <Button
                      disabled={
                        !canBulkDelete ||
                        bulkUpdateProjectsMutation.isPending ||
                        bulkDeleteProjectsMutation.isPending
                      }
                      onClick={() => void handleBulkDeleteProjects()}
                      size="sm"
                      type="button"
                      variant="destructive"
                    >
                      {bulkDeleteProjectsMutation.isPending ? "Deleting..." : "Delete selected"}
                    </Button>
                  </div>
                </SurfaceCard>
              </m.div>
            ) : null}

            {projectsQuery.isLoading ? <LoadingBlock label="Loading lessons..." /> : null}
            {projectsQuery.isError ? (
              <FeedbackBlock
                description={getErrorMessage(projectsQuery.error, "Could not load lessons")}
                title="Could not load lessons"
                tone="error"
              />
            ) : null}

            {!projectsQuery.isLoading && !projectsQuery.isError && filteredProjects.length === 0 ? (
              <div className="space-y-4">
                <ProjectCreateCard to="/projects/new" />
                <EmptyState
                  action={
                    <Button onClick={() => setStatusFilter("ALL")} type="button" variant="outline">
                      All lessons
                    </Button>
                  }
                  description={
                    allProjects.length === 0
                      ? "No lessons yet. Create one from here."
                      : "No lessons match these filters. Try another search or status."
                  }
                  title={allProjects.length === 0 ? "No lessons" : "No matching lessons"}
                />
                <div className="px-1 text-sm font-normal text-foreground/80">
                  <Link className="inline-flex items-center gap-1" to="/projects">
                    Back to lessons
                    <span aria-hidden="true">→</span>
                  </Link>
                </div>
              </div>
            ) : null}

            {!projectsQuery.isLoading && !projectsQuery.isError ? (
              <m.div className="space-y-6" layout variants={ewStaggerItemVariants}>
                {groupedProjects.map((group) => (
                  <m.div key={group.status} className="space-y-3" layout>
                    <div className="flex items-center justify-between gap-3 px-1">
                      <h2 className="text-sm font-medium text-foreground">{group.label}</h2>
                      <span className="text-xs text-muted-foreground">
                        {countLabel(group.items.length, "lesson")}
                      </span>
                    </div>

                    <div className="space-y-3">
                      {group.items.map((project) => (
                        <m.div
                          key={project.id}
                          className="grid grid-cols-[auto_minmax(0,1fr)] items-start gap-3"
                          layout
                        >
                          <div className="pt-4">
                            <Checkbox
                              aria-label={`Select lesson ${project.name}`}
                              checked={selectedProjectIds.includes(project.id)}
                              onCheckedChange={() => handleToggleProject(project.id)}
                            />
                          </div>
                            <ProjectCard
                              action={
                              canDeleteProject(project) ? (
                                <Button
                                  aria-label={`Delete lesson ${project.name}`}
                                  className="shrink-0 text-rose-600 hover:bg-rose-50 hover:text-rose-700"
                                  disabled={
                                    bulkUpdateProjectsMutation.isPending ||
                                    bulkDeleteProjectsMutation.isPending ||
                                    deleteProjectMutation.isPending
                                  }
                                  onClick={() => void handleDeleteProject(project)}
                                  size="sm"
                                  type="button"
                                  variant="ghost"
                                >
                                  {deletingProjectId === project.id ? "Deleting..." : "Delete"}
                                </Button>
                              ) : undefined
                            }
                            ariaLabel={project.name}
                            className="min-w-0"
                            subtitle={[
                              getProjectStatusLabel(project.status),
                              formatChineseDate(project.updatedAt),
                              countLabel(project.metrics.materialCount, "material"),
                            ].join(" · ")}
                            title={[project.name, project.chapterTitle].filter(Boolean).join(" · ")}
                            to={`/projects/${project.id}`}
                            variant="long"
                          />
                        </m.div>
                      ))}
                    </div>
                  </m.div>
                ))}
              </m.div>
            ) : null}
          </m.div>
        }
      />
    </PageScaffold>
  );
}
