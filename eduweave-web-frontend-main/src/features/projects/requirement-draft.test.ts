import { describe, expect, it } from "@voidzero-dev/vite-plus-test";

import { buildRequirementSummary, requirementNoteForGeneration } from "@/features/projects/requirement-draft";

describe("requirement draft helpers", () => {
  it("builds fallback summary from plain lines", () => {
    const summary = buildRequirementSummary("First line\nSecond line\nThird line\nFourth line");

    expect(summary[0]?.[1]).toBe("First line");
    expect(summary[1]?.[1]).toBe("Second line");
    expect(summary[2]?.[1]).toBe("Third line");
    expect(summary[3]?.[1]).toBe("Fourth line");
  });

  it("reads labelled lines into their fields without the label", () => {
    const summary = buildRequirementSummary(
      "Teaching goal: compare search paths\nkey points: insertion and deletion\nclass format: paired discussion\noutput: slides with worked examples",
    );

    expect(summary[0]?.[1]).toBe("compare search paths");
    expect(summary[1]?.[1]).toBe("insertion and deletion");
    expect(summary[2]?.[1]).toBe("paired discussion");
    expect(summary[3]?.[1]).toBe("slides with worked examples");
  });

  it("leaves fields empty for the blank template and for unrelated labels", () => {
    const template = buildRequirementSummary("Goals:\nKey points:\nClass format:\nOutput:");
    expect(template.map(([, value]) => value.startsWith("Still needed"))).toEqual([true, true, true, true]);

    const note = buildRequirementSummary("Subject: Algorithms\nDuration: 50 minutes\nGoals: trace BFS by hand.");
    expect(note[0]?.[1]).toBe("trace BFS by hand");
    expect(note[1]?.[1]).toBe("Still needed: key points");

    const oneLine = buildRequirementSummary(
      "Subject: Algorithms. Topic: Hash tables. Duration: 40 minutes. Goal: compare chaining and open addressing.",
    );
    expect(oneLine[0]?.[1]).toBe("compare chaining and open addressing");
    expect(oneLine[1]?.[1]).toBe("Still needed: key points");
  });

  it("leaves out empty labelled lines of the note template", () => {
    expect(requirementNoteForGeneration("Goals:\nKey points:\nClass format:\nOutput:")).toBe("");
    expect(requirementNoteForGeneration("Goals:\nKeep slides to four bullets.\nOutput: slides")).toBe(
      "Keep slides to four bullets.\nOutput: slides",
    );
  });
});
