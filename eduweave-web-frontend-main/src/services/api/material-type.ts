import type { FileType } from "@/services/api/types";

const extensionMaterialTypeMap: Record<string, FileType> = {
  pdf: "PDF",
  doc: "DOCX",
  docx: "DOCX",
  ppt: "PPTX",
  pptx: "PPTX",
  png: "IMAGE",
  jpg: "IMAGE",
  jpeg: "IMAGE",
  gif: "IMAGE",
  webp: "IMAGE",
  bmp: "IMAGE",
  svg: "IMAGE",
  heic: "IMAGE",
  heif: "IMAGE",
  mp3: "AUDIO",
  wav: "AUDIO",
  m4a: "AUDIO",
  aac: "AUDIO",
  ogg: "AUDIO",
  flac: "AUDIO",
  mp4: "VIDEO",
  mov: "VIDEO",
  avi: "VIDEO",
  mkv: "VIDEO",
  webm: "VIDEO",
};

function getFileExtension(fileName: string) {
  const segments = fileName.split(".");
  return segments.length > 1 ? segments.at(-1)?.toLowerCase() : undefined;
}

export function inferMaterialTypeFromMimeType(mimeType: string | undefined) {
  if (!mimeType) {
    return undefined;
  }

  const normalizedMimeType = mimeType.toLowerCase();

  if (normalizedMimeType === "application/pdf") {
    return "PDF" as const;
  }

  if (
    normalizedMimeType.includes("wordprocessingml.document") ||
    normalizedMimeType === "application/msword"
  ) {
    return "DOCX" as const;
  }

  if (
    normalizedMimeType.includes("presentationml.presentation") ||
    normalizedMimeType === "application/vnd.ms-powerpoint"
  ) {
    return "PPTX" as const;
  }

  if (normalizedMimeType.startsWith("image/")) {
    return "IMAGE" as const;
  }

  if (normalizedMimeType.startsWith("audio/")) {
    return "AUDIO" as const;
  }

  if (normalizedMimeType.startsWith("video/")) {
    return "VIDEO" as const;
  }

  return undefined;
}

export function inferMaterialType(input: { fileName?: string; mimeType?: string }) {
  const extension = input.fileName ? getFileExtension(input.fileName) : undefined;

  if (extension && extensionMaterialTypeMap[extension]) {
    return extensionMaterialTypeMap[extension];
  }

  return inferMaterialTypeFromMimeType(input.mimeType);
}
