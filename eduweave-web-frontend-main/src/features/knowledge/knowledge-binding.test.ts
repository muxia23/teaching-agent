import { describe, expect, it } from "@voidzero-dev/vite-plus-test";

import {
  getKnowledgeBaseDetail,
  getKnowledgeIdsBoundToProject,
  listKnowledgeBases,
  toggleKnowledgeProjectBinding,
} from "@/features/knowledge/knowledge-binding";

function resetMockWindow() {
  const storage = new Map<string, string>();

  const mockWindow = {
    localStorage: {
      clear() {
        storage.clear();
      },
      getItem(key: string) {
        return storage.get(key) ?? null;
      },
      key(index: number) {
        return Array.from(storage.keys())[index] ?? null;
      },
      removeItem(key: string) {
        storage.delete(key);
      },
      setItem(key: string, value: string) {
        storage.set(key, value);
      },
      get length() {
        return storage.size;
      },
    },
  };

  Object.defineProperty(globalThis, "window", {
    configurable: true,
    value: mockWindow,
    writable: true,
  });
}

describe("knowledge binding helpers", () => {
  it("lists knowledge bases", () => {
    resetMockWindow();
    window.localStorage.clear();
    expect(listKnowledgeBases().length > 0).toBe(true);
  });

  it("finds a knowledge base detail", () => {
    resetMockWindow();
    window.localStorage.clear();
    expect(getKnowledgeBaseDetail("kb-1")?.title).toBe("Binary search trees");
  });

  it("finds knowledge bases bound to a project", () => {
    resetMockWindow();
    window.localStorage.clear();
    toggleKnowledgeProjectBinding("kb-1", "project-1");
    toggleKnowledgeProjectBinding("kb-2", "project-1");
    toggleKnowledgeProjectBinding("kb-2", "project-2");

    expect(JSON.stringify(getKnowledgeIdsBoundToProject("project-1"))).toBe(
      JSON.stringify(["kb-1", "kb-2"]),
    );
    expect(JSON.stringify(getKnowledgeIdsBoundToProject("project-2"))).toBe(
      JSON.stringify(["kb-2"]),
    );
  });
});
