import { describe, expect, it } from "@voidzero-dev/vite-plus-test";

import { needsFixLabel } from "@/features/generation/slide-progress";

const slide = (slideIndex: number, status: "PENDING" | "DONE" | "NEEDS_FIX") => ({ slideIndex, title: "T", status });

describe("needsFixLabel", () => {
  it("is empty when every slide is fine", () => {
    expect(needsFixLabel({ slides: [slide(1, "DONE"), slide(2, "PENDING")] })).toBeNull();
  });

  it("names one or several slides", () => {
    expect(needsFixLabel({ slides: [slide(1, "DONE"), slide(7, "NEEDS_FIX")] })).toBe("Slide 7");
    expect(needsFixLabel({ slides: [slide(3, "NEEDS_FIX"), slide(7, "NEEDS_FIX"), slide(12, "NEEDS_FIX")] })).toBe(
      "Slides 3, 7 and 12",
    );
  });
});
