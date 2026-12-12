import { describe, expect, it } from "@voidzero-dev/vite-plus-test";

import { courseLibraryMaterialsPath, summarizeLibrary } from "@/features/courses/course-library-panel";

describe("course library panel", () => {
  it("says how many course materials can be searched", () => {
    expect(summarizeLibrary([])).toBe("No course materials yet.");
    expect(summarizeLibrary(["PARSED", "PARSED"])).toBe("2 of 2 ready to search.");
    expect(summarizeLibrary(["PARSED", "PARSING", "UPLOADED", "FAILED"])).toBe(
      "1 of 4 ready to search · 2 not read yet · 1 could not be read.",
    );
  });

  it("links to the library materials with a way back to the course", () => {
    expect(courseLibraryMaterialsPath("proj_lib", "course_1")).toBe(
      "/projects/proj_lib/materials?course=course_1",
    );
  });
});
