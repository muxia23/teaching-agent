import { describe, expect, it } from "@voidzero-dev/vite-plus-test";

import { getKnowledgeBaseDetail, listKnowledgeBases } from "@/features/knowledge/knowledge-data";

describe("knowledge data helpers", () => {
  it("lists demo knowledge bases", async () => {
    const knowledgeBases = await listKnowledgeBases();

    expect(knowledgeBases.length > 0).toBe(true);
    expect(knowledgeBases[0]?.title.length > 0).toBe(true);
  });

  it("builds a demo knowledge base detail", async () => {
    const detail = await getKnowledgeBaseDetail("kb-1");

    expect(detail?.title).toBe("Binary search trees");
    expect(detail?.files.length).toBe(3);
    expect(detail?.fragments.length).toBe(3);
  });
});
