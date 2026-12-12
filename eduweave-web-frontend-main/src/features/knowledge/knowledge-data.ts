import { formatDisplayDate } from "@/lib/format";
import { isDemoMode } from "@/lib/env";
import { knowledgeBaseSummary } from "@/lib/mock-data";
import { listProjectFragments } from "@/services/api/fragments-service";
import { listProjectMaterials } from "@/services/api/materials-service";
import { getProject, listProjects } from "@/services/api/projects-service";
import type { FragmentSummary, MaterialSummary } from "@/services/api/types";

export type KnowledgeBaseSummaryItem = {
  id: string;
  title: string;
  description: string;
  fileCount: number;
  fragmentCount: number;
  updatedAt: string;
  tags: string[];
  fileNames: string[];
  sourceProjectId?: string;
};

export type KnowledgeBaseDetail = KnowledgeBaseSummaryItem & {
  files: MaterialSummary[];
  fragments: FragmentSummary[];
};

function buildKnowledgeTags(input: { tags?: string[]; subject: string; gradeLevel?: string }) {
  if (input.tags?.length) {
    return [...new Set(input.tags.filter((value) => value.length > 0))];
  }

  return [
    ...new Set(
      [input.subject, input.gradeLevel].filter(
        (value): value is string => typeof value === "string" && value.length > 0,
      ),
    ),
  ];
}

function buildProjectKnowledgeDescription(project: {
  description?: string;
  subject: string;
  gradeLevel?: string;
  chapterTitle?: string;
  metrics: { fragmentCount: number };
}) {
  if (project.description) {
    return project.description;
  }

  return `${[project.subject, project.gradeLevel, project.chapterTitle].filter(Boolean).join(" · ")} · ${project.metrics.fragmentCount} passages saved`;
}

export async function listKnowledgeBases() {
  if (isDemoMode) {
    return knowledgeBaseSummary.map<KnowledgeBaseSummaryItem>((entry) => ({
      id: entry.id,
      title: entry.title,
      description: entry.description,
      fileCount: entry.fileCount,
      fragmentCount: entry.fileCount * 4,
      updatedAt: entry.updatedLabel,
      tags: entry.tags,
      fileNames: entry.fileNames,
    }));
  }

  const projectPage = await listProjects();

  return [...projectPage.items]
    .sort((left, right) => new Date(right.updatedAt).getTime() - new Date(left.updatedAt).getTime())
    .map<KnowledgeBaseSummaryItem>((project) => ({
      id: project.id,
      title: project.name,
      description: buildProjectKnowledgeDescription(project),
      fileCount: project.metrics.materialCount,
      fragmentCount: project.metrics.fragmentCount,
      updatedAt: project.updatedAt,
      tags: buildKnowledgeTags(project),
      fileNames: [],
      sourceProjectId: project.id,
    }));
}

export async function getKnowledgeBaseDetail(knowledgeId: string) {
  if (isDemoMode) {
    const entry = knowledgeBaseSummary.find((item) => item.id === knowledgeId);

    if (!entry) {
      return null;
    }

    return {
      id: entry.id,
      title: entry.title,
      description: entry.description,
      fileCount: entry.fileCount,
      fragmentCount: entry.fileCount * 4,
      updatedAt: entry.updatedLabel,
      tags: entry.tags,
      fileNames: entry.fileNames,
      files: entry.fileNames.map<MaterialSummary>((fileName, index) => ({
        id: `${entry.id}-file-${index + 1}`,
        projectId: entry.id,
        title: fileName,
        originalFileName: fileName,
        fileType: fileName.endsWith(".docx") ? "DOCX" : fileName.endsWith(".pptx") ? "PPTX" : "PDF",
        mimeType: "application/octet-stream",
        fileSize: 320_000 + index * 120_000,
        parseStatus: "PARSED",
        storageProvider: "demo",
        storageKey: `knowledge/${entry.id}/${fileName}`,
        createdAt: new Date().toISOString(),
        updatedAt: new Date().toISOString(),
      })),
      fragments: entry.fileNames.map<FragmentSummary>((fileName, index) => ({
        id: `${entry.id}-fragment-${index + 1}`,
        projectId: entry.id,
        materialId: `${entry.id}-file-${index + 1}`,
        materialTitle: fileName,
        fragmentType: "PARAGRAPH",
        anchor: {
          anchorType: "PAGE_PARAGRAPH",
          locationLabel: `Passage ${index + 1}`,
          page: index + 1,
        },
        snippet: `Passage ${index + 1} from ${entry.title}, ready to cite while generating.`,
        createdAt: new Date().toISOString(),
      })),
    } satisfies KnowledgeBaseDetail;
  }

  const [project, materialPage, fragmentPage] = await Promise.all([
    getProject(knowledgeId),
    listProjectMaterials(knowledgeId),
    listProjectFragments(knowledgeId, {
      pageSize: 100,
      sortDirection: "DESC",
    }),
  ]);

  if (!project) {
    return null;
  }

  return {
    id: project.id,
    title: project.name,
    description: buildProjectKnowledgeDescription(project),
    fileCount: materialPage.items.length,
    fragmentCount: project.metrics.fragmentCount,
    updatedAt: project.updatedAt,
    tags: buildKnowledgeTags(project),
    fileNames: materialPage.items.slice(0, 6).map((item) => item.title),
    files: materialPage.items,
    fragments: fragmentPage.items,
    sourceProjectId: project.id,
  } satisfies KnowledgeBaseDetail;
}

export function getKnowledgeUpdatedLabel(updatedAt: string) {
  return updatedAt.startsWith("Updated ") ? updatedAt : `Updated ${formatDisplayDate(updatedAt)}`;
}
