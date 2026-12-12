import { describe, expect, it } from "@voidzero-dev/vite-plus-test";

import { formatDisplayDate, formatFileSize } from "@/lib/format";

describe("format helpers", () => {
  it("formats empty date safely", () => {
    expect(formatDisplayDate()).toBe("--");
  });

  it("formats invalid date by returning original value", () => {
    expect(formatDisplayDate("invalid-date")).toBe("invalid-date");
  });

  it("formats file sizes with units", () => {
    expect(formatFileSize(1024)).toBe("1.0 KB");
    expect(formatFileSize(1024 * 1024)).toBe("1.0 MB");
  });

  it("formats missing file size safely", () => {
    expect(formatFileSize()).toBe("--");
  });
});
