import { describe, expect, it } from "@voidzero-dev/vite-plus-test";

import { candidateButtons } from "@/features/preferences/preference-actions";

const actions = (relation: "NEW" | "CONFLICT" | "REFINE", courseId: string | null) =>
  candidateButtons({ relation, courseId }).map((button) => button.action);

describe("candidateButtons", () => {
  it("offers course-only saving inside a course", () => {
    expect(actions("NEW", "course_1")).toEqual(["ACCEPT", "ACCEPT_COURSE", "REJECT"]);
    expect(actions("CONFLICT", "course_1")).toEqual(["ACCEPT", "ACCEPT_COURSE", "REJECT"]);
  });

  it("drops course-only saving outside a course", () => {
    expect(actions("NEW", null)).toEqual(["ACCEPT", "REJECT"]);
    expect(actions("CONFLICT", null)).toEqual(["ACCEPT", "REJECT"]);
  });

  it("asks only to update or skip a refinement", () => {
    expect(actions("REFINE", "course_1")).toEqual(["ACCEPT", "REJECT"]);
  });
});
