import { describe, expect, it } from "@voidzero-dev/vite-plus-test";

import { groupPreferences } from "@/pages/preferences-page";
import type { TeacherPreference } from "@/services/api/preferences-service";

const item = (id: string, courseId: string | null, courseName: string | null): TeacherPreference => ({
  id,
  courseId,
  courseName,
  category: "density",
  statement: id,
  sourceText: null,
  active: true,
  hits: 1,
  updatedAt: "2026-12-04T10:00:00Z",
});

describe("groupPreferences", () => {
  it("puts all-lesson preferences first, then each course", () => {
    const groups = groupPreferences([item("a", "c1", "CS210"), item("b", null, null), item("c", "c1", "CS210")]);
    expect(groups.map((group) => group.title)).toEqual(["All lessons", "CS210"]);
    expect(groups[1].items.map((preference) => preference.id)).toEqual(["a", "c"]);
  });

  it("leaves out empty groups", () => {
    expect(groupPreferences([item("a", "c1", "CS210")]).map((group) => group.title)).toEqual(["CS210"]);
  });
});
