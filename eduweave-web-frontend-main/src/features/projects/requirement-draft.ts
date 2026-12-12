const requirementDraftPrefix = "eduweave.requirement-draft";

type RequirementDraftRecord = {
  content: string;
  updatedAt: string;
};

function isBrowser() {
  return typeof window !== "undefined";
}

function getRequirementDraftKey(projectId: string) {
  return `${requirementDraftPrefix}.${projectId}`;
}

export function readRequirementDraft(projectId: string) {
  if (!isBrowser()) {
    return null;
  }

  const rawValue = window.localStorage.getItem(getRequirementDraftKey(projectId));

  if (!rawValue) {
    return null;
  }

  try {
    return JSON.parse(rawValue) as RequirementDraftRecord;
  } catch {
    return null;
  }
}

export function saveRequirementDraft(projectId: string, content: string) {
  if (!isBrowser()) {
    return null;
  }

  const record: RequirementDraftRecord = {
    content,
    updatedAt: new Date().toISOString(),
  };

  window.localStorage.setItem(getRequirementDraftKey(projectId), JSON.stringify(record));
  return record;
}

export function clearRequirementDraft(projectId: string) {
  if (!isBrowser()) {
    return;
  }

  window.localStorage.removeItem(getRequirementDraftKey(projectId));
}

const requirementFields = [
  { label: "Goals", missing: "Still needed: teaching goals", keywords: ["goal", "objective", "aim"] },
  { label: "Key points", missing: "Still needed: key points", keywords: ["key point", "difficulty", "focus"] },
  {
    label: "Class format",
    missing: "Still needed: class format",
    keywords: ["interaction", "discussion", "activity", "format"],
  },
  { label: "Output", missing: "Still needed: output preference", keywords: ["output", "slides", "style"] },
] as const;

/**
 * Reads the teacher's requirement note into the four setup fields. "Label: value" lines fill the field
 * their label names (an empty value or an unknown label such as "Duration:" fills nothing). Only a note
 * with no labels at all is read line by line in field order.
 */
export function buildRequirementSummary(content: string) {
  const lines = content
    .split(/\n+/)
    // "Subject: X. Goal: Y." on one line holds two labelled parts
    .flatMap((line) => line.split(/(?<=[.;。；])\s+(?=[A-Za-z][A-Za-z ]{0,30}[:：])/))
    .map((line) => line.trim())
    .filter(Boolean);
  const values: (string | undefined)[] = requirementFields.map(() => undefined);
  const unlabeled: string[] = [];
  let hasLabels = false;

  for (const line of lines) {
    const labeled = /^([^:：]{1,40})[:：]\s*(.*)$/.exec(line);
    if (!labeled) {
      unlabeled.push(line);
      continue;
    }
    hasLabels = true;
    const name = labeled[1].toLowerCase();
    const value = labeled[2].trim().replace(/[.;:。；：]+$/, "");
    const index = requirementFields.findIndex(({ keywords }) =>
      keywords.some((keyword) => name.includes(keyword)),
    );
    if (index >= 0 && value && values[index] === undefined) {
      values[index] = value;
    }
  }
  if (!hasLabels) {
    unlabeled.slice(0, requirementFields.length).forEach((line, index) => {
      values[index] = line;
    });
  }

  return requirementFields.map(({ label, missing }, index) => [label, values[index] ?? missing] as const);
}

/** The note as sent with a generation: template lines such as "Goals:" with nothing after them are left out. */
export function requirementNoteForGeneration(content: string) {
  return content
    .split("\n")
    .filter((line) => !/^\s*[A-Za-z][A-Za-z ]{0,30}[:：]\s*$/.test(line))
    .join("\n")
    .trim();
}
