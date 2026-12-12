import { describe, expect, it } from "@voidzero-dev/vite-plus-test";

import { findPartMismatch } from "@/features/artifacts/ask-ai-part";

describe("findPartMismatch", () => {
  const text = ["body"];
  const diagrams = ["visual"];

  it("flags a text instruction sent to the diagram only", () => {
    expect(findPartMismatch("visual", "Make the bullets shorter", text, diagrams)).toEqual({
      mentioned: "the slide text",
      suggestedPart: "body",
    });
  });

  it("flags a diagram instruction sent to the body only", () => {
    expect(findPartMismatch("body", "Add the delete step to the diagram", text, diagrams)).toEqual({
      mentioned: "the diagram",
      suggestedPart: "visual",
    });
  });

  it("stays quiet when the instruction matches the part, is vague, or targets the whole slide", () => {
    expect(findPartMismatch("visual", "Add an arrow from the root to the new node", text, diagrams)).toBeNull();
    expect(findPartMismatch("body", "Use a student course-selection system as the example", text, diagrams)).toBeNull();
    expect(findPartMismatch("all", "Make the bullets shorter", text, diagrams)).toBeNull();
  });

  it("suggests the whole slide when the text sits in several parts", () => {
    expect(findPartMismatch("title", "Shorten the bullets", ["left", "right"], [])?.suggestedPart).toBe("all");
  });
});
