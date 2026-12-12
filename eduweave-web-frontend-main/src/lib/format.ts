export function formatDisplayDate(value?: string) {
  if (!value) {
    return "--";
  }

  const date = new Date(value);

  if (Number.isNaN(date.getTime())) {
    return value;
  }

  return formatEnglishDate(date);
}

const englishDateFormatter = new Intl.DateTimeFormat("en-GB", {
  day: "numeric",
  month: "short",
  year: "numeric",
});

function formatEnglishDate(date: Date) {
  return englishDateFormatter.format(date);
}

export function formatChineseDate(value?: string) {
  if (!value) {
    return "--";
  }

  const date = new Date(value);

  if (Number.isNaN(date.getTime())) {
    return value;
  }

  return formatEnglishDate(date);
}

export function countLabel(count: number, singular: string, plural = `${singular}s`) {
  return `${count} ${count === 1 ? singular : plural}`;
}

export function nameInitials(name: string | undefined, fallback = "TA") {
  const trimmed = name?.trim();

  if (!trimmed) {
    return fallback;
  }

  const parts = trimmed.split(/\s+/).filter(Boolean);

  if (parts.length >= 2) {
    return `${parts[0]?.[0] ?? ""}${parts[1]?.[0] ?? ""}`.toUpperCase();
  }

  const chars = Array.from(parts[0] ?? "");

  if (chars.length <= 1) {
    return (chars[0] ?? fallback).toUpperCase();
  }

  if (/[\u3400-\u9fff]/.test(chars[0] ?? "")) {
    return chars.slice(0, 2).join("");
  }

  return chars.slice(0, 2).join("").toUpperCase();
}

export function formatFileSize(size?: number) {
  if (!size || size <= 0) {
    return "--";
  }

  const units = ["B", "KB", "MB", "GB"];
  let value = size;
  let unitIndex = 0;

  while (value >= 1024 && unitIndex < units.length - 1) {
    value /= 1024;
    unitIndex += 1;
  }

  return `${value.toFixed(value >= 10 || unitIndex === 0 ? 0 : 1)} ${units[unitIndex]}`;
}
