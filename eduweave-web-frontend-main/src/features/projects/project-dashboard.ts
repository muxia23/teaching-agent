import type { ArtifactSummary, GenerationJobSummary, Project } from "@/services/api/types";

export type ProjectStatusFilter = "ALL" | Project["status"];
export type ProjectSortKey = "UPDATED_DESC" | "CREATED_DESC" | "NAME_ASC";

const projectStatusOrder: Project["status"][] = ["ACTIVE", "DRAFT", "ARCHIVED"];
const projectStatusLabelMap: Record<Project["status"], string> = {
  ACTIVE: "Active",
  DRAFT: "Draft",
  ARCHIVED: "Archived",
};

export function buildProjectSummary(projects: Project[]) {
  return {
    total: projects.length,
    active: projects.filter((project) => project.status === "ACTIVE").length,
    draft: projects.filter((project) => project.status === "DRAFT").length,
    archived: projects.filter((project) => project.status === "ARCHIVED").length,
    materials: projects.reduce((total, project) => total + project.metrics.materialCount, 0),
    artifacts: projects.reduce((total, project) => total + project.metrics.artifactCount, 0),
    jobs: projects.reduce((total, project) => total + project.metrics.generationJobCount, 0),
  };
}

export function filterProjects(
  projects: Project[],
  keyword: string,
  statusFilter: ProjectStatusFilter,
) {
  return projects.filter((project) => {
    const matchesStatus = statusFilter === "ALL" || project.status === statusFilter;
    const normalizedKeyword = keyword.trim().toLowerCase();

    if (!matchesStatus) {
      return false;
    }

    if (!normalizedKeyword) {
      return true;
    }

    const searchableText = [
      project.name,
      project.subject,
      project.gradeLevel,
      project.chapterTitle,
      project.description,
      project.tags?.join(" "),
    ]
      .filter(Boolean)
      .join(" ")
      .toLowerCase();

    return searchableText.includes(normalizedKeyword);
  });
}

export function sortProjects(projects: Project[], sortKey: ProjectSortKey) {
  return [...projects].sort((left, right) => {
    if (sortKey === "NAME_ASC") {
      return left.name.localeCompare(right.name, "zh-CN");
    }

    if (sortKey === "CREATED_DESC") {
      return new Date(right.createdAt).getTime() - new Date(left.createdAt).getTime();
    }

    return new Date(right.updatedAt).getTime() - new Date(left.updatedAt).getTime();
  });
}

export function groupProjectsByStatus(projects: Project[]) {
  return projectStatusOrder
    .map((status) => ({
      status,
      label: projectStatusLabelMap[status],
      items: projects.filter((project) => project.status === status),
    }))
    .filter((group) => group.items.length > 0);
}

export function buildRecentJobs(
  projects: Project[],
  jobPages: Array<{ items: GenerationJobSummary[] } | undefined>,
) {
  return jobPages
    .flatMap((page, index) =>
      (page?.items ?? []).map((job) => ({
        ...job,
        projectName: projects[index]?.name ?? "Unknown lesson",
      })),
    )
    .sort((left, right) => {
      const rightTime = new Date(right.updatedAt ?? right.createdAt).getTime();
      const leftTime = new Date(left.updatedAt ?? left.createdAt).getTime();
      return rightTime - leftTime;
    })
    .slice(0, 5);
}

export function buildRecentArtifacts(
  projects: Project[],
  artifactPages: Array<{ items: ArtifactSummary[] } | undefined>,
) {
  return artifactPages
    .flatMap((page, index) =>
      (page?.items ?? []).map((artifact) => ({
        ...artifact,
        projectName: projects[index]?.name ?? "Unknown lesson",
      })),
    )
    .sort((left, right) => new Date(right.createdAt).getTime() - new Date(left.createdAt).getTime())
    .slice(0, 5);
}
