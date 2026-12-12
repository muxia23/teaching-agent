import { knowledgeBaseSummary } from "@/lib/mock-data";

const bindingStorageKey = "eduweave.knowledge.bindings";

type KnowledgeBindings = Record<string, string[]>;

function isBrowser() {
  return typeof window !== "undefined";
}

function readAllBindings(): KnowledgeBindings {
  if (!isBrowser()) {
    return {};
  }

  const rawValue = window.localStorage.getItem(bindingStorageKey);

  if (!rawValue) {
    return {};
  }

  try {
    return JSON.parse(rawValue) as KnowledgeBindings;
  } catch {
    return {};
  }
}

function saveAllBindings(bindings: KnowledgeBindings) {
  if (!isBrowser()) {
    return;
  }

  window.localStorage.setItem(bindingStorageKey, JSON.stringify(bindings));
}

export function listKnowledgeBases() {
  return knowledgeBaseSummary;
}

export function getKnowledgeBaseDetail(knowledgeId: string) {
  return knowledgeBaseSummary.find((item) => item.id === knowledgeId) ?? null;
}

export function getBoundProjectIds(knowledgeId: string) {
  const bindings = readAllBindings();
  return bindings[knowledgeId] ?? [];
}

export function getKnowledgeIdsBoundToProject(projectId: string) {
  const bindings = readAllBindings();

  return Object.entries(bindings)
    .filter(([, projectIds]) => projectIds.includes(projectId))
    .map(([knowledgeId]) => knowledgeId);
}

export function toggleKnowledgeProjectBinding(knowledgeId: string, projectId: string) {
  const bindings = readAllBindings();
  const currentProjectIds = new Set(bindings[knowledgeId] ?? []);

  if (currentProjectIds.has(projectId)) {
    currentProjectIds.delete(projectId);
  } else {
    currentProjectIds.add(projectId);
  }

  bindings[knowledgeId] = Array.from(currentProjectIds);
  saveAllBindings(bindings);
  return bindings[knowledgeId];
}
