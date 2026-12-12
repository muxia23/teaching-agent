import { describe, expect, it } from "@voidzero-dev/vite-plus-test";

import { clarificationFromUnderstanding, nextClarificationQuestion } from "@/features/projects/clarification";

describe("clarification", () => {
  it("applies duration and goals from an understand result", () => {
    const result = clarificationFromUnderstanding(
      {
        subject: "Algorithms",
        topic: "Hash tables",
        durationMinutes: 40,
        goals: "Compare chaining and open addressing.",
      },
      {
        gradeLevel: "Year 2",
        subject: "Data structures",
      },
    );

    expect(result.durationMinutes).toBe(40);
    expect(result.goals).toBe("Compare chaining and open addressing.");
    expect(result.topic).toBe("Hash tables");
    expect(result.question).toBeUndefined();
  });

  it("asks for the first detail that is still empty", () => {
    const result = clarificationFromUnderstanding(
      {
        subject: "Algorithms",
        durationMinutes: "40",
      },
      {},
    );

    expect(result.durationMinutes).toBe(40);
    expect(result.question).toBe("What topic should the lesson cover?");
  });

  it("keeps earlier fields when the next note only adds a duration", () => {
    const first = clarificationFromUnderstanding(
      {
        topic: "Dijkstra shortest paths",
      },
      {},
    );
    const second = clarificationFromUnderstanding(
      {
        durationMinutes: 55,
      },
      first,
    );

    expect(second.topic).toBe("Dijkstra shortest paths");
    expect(second.durationMinutes).toBe(55);
    expect(second.question).toBe("What subject is this lesson for?");
    expect(nextClarificationQuestion({ ...second, subject: "Algorithms" })).toBe(
      "Which year or level is the class?",
    );
  });
});
