import { describe, expect, it } from "@voidzero-dev/vite-plus-test";

import { hasDiagram, slotToText, textToSlot } from "./slide-text";

describe("slide text editing", () => {
  it("writes every block type as plain editable text", () => {
    const text = slotToText({
      blocks: [
        { type: "heading", text: "Case 1" },
        { type: "paragraph", text: "Insert as in a BST." },
        { type: "bullets", items: ["Recolour", { text: "Rotate", items: ["left", "right"] }] },
        { type: "code", language: "java", code: "if (x) {\n  y();\n}" },
      ],
    });
    expect(text).toBe(
      "## Case 1\n\nInsert as in a BST.\n\n- Recolour\n- Rotate\n  - left\n  - right\n\n```java\nif (x) {\n  y();\n}\n```",
    );
  });

  it("round-trips back to the same blocks", () => {
    const slot = {
      blocks: [
        { type: "heading" as const, text: "Case 1" },
        { type: "paragraph" as const, text: "Insert as in a BST." },
        { type: "bullets" as const, items: ["Recolour", { text: "Rotate", items: ["left", "right"] }] },
        { type: "code" as const, language: "java", code: "if (x) {\n  y();\n}" },
      ],
    };
    expect(textToSlot(slotToText(slot), slot)).toEqual(slot);
  });

  it("joins wrapped paragraph lines and keeps plain string slots as strings", () => {
    expect(textToSlot("First line\nsecond line", { blocks: [] })).toEqual({
      blocks: [{ type: "paragraph", text: "First line second line" }],
    });
    expect(textToSlot("  Week 7  ", "Week 6")).toBe("Week 7");
    expect(slotToText(["a", "b"])).toBe("- a\n- b");
  });

  it("treats an emptied slot as removed", () => {
    expect(textToSlot("  \n ", { blocks: [{ type: "paragraph", text: "x" }] })).toBeUndefined();
  });

  it("recognises diagram slots, which are not text-editable", () => {
    expect(hasDiagram({ blocks: [{ type: "svg", svg: "<rect/>" }] })).toBe(true);
    expect(hasDiagram("<rect/>")).toBe(false);
  });
});
