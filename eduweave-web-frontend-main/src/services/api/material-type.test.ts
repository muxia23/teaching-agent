import { describe, expect, it } from "@voidzero-dev/vite-plus-test";

import { inferMaterialType, inferMaterialTypeFromMimeType } from "@/services/api/material-type";

describe("material type helpers", () => {
  it("infers material type from file extension first", () => {
    expect(
      inferMaterialType({
        fileName: "textbook-notes.PDF",
        mimeType: "application/octet-stream",
      }),
    ).toBe("PDF");
    expect(
      inferMaterialType({
        fileName: "lesson-plan.docx",
        mimeType: "application/octet-stream",
      }),
    ).toBe("DOCX");
    expect(
      inferMaterialType({
        fileName: "slides.pptx",
        mimeType: "application/octet-stream",
      }),
    ).toBe("PPTX");
  });

  it("falls back to mime type when file extension is unavailable", () => {
    expect(inferMaterialTypeFromMimeType("image/png")).toBe("IMAGE");
    expect(inferMaterialTypeFromMimeType("audio/wav")).toBe("AUDIO");
    expect(inferMaterialTypeFromMimeType("video/mp4")).toBe("VIDEO");
  });

  it("returns undefined for unsupported file types", () => {
    expect(
      inferMaterialType({
        fileName: "notes.txt",
        mimeType: "text/plain",
      }),
    ).toBe(undefined);
  });
});
