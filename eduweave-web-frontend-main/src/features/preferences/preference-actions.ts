import type { CandidateAction, PreferenceCandidate } from "@/services/api/preferences-service";

export type CandidateButton = { action: CandidateAction; label: string; primary?: boolean };

/** The buttons a suggestion offers. "Only this course" needs the lesson to be part of a course. */
export function candidateButtons(candidate: Pick<PreferenceCandidate, "relation" | "courseId">): CandidateButton[] {
  const inCourse = Boolean(candidate.courseId);
  if (candidate.relation === "CONFLICT") {
    return [
      { action: "ACCEPT", label: "Use the new one", primary: true },
      ...(inCourse
        ? [{ action: "ACCEPT_COURSE" as const, label: "Keep both, new one for this course only" }]
        : []),
      { action: "REJECT", label: "Keep the old one" },
    ];
  }
  if (candidate.relation === "REFINE") {
    return [
      { action: "ACCEPT", label: "Update it", primary: true },
      { action: "REJECT", label: "Not now" },
    ];
  }
  return [
    { action: "ACCEPT", label: "Remember", primary: true },
    ...(inCourse ? [{ action: "ACCEPT_COURSE" as const, label: "Only for this course" }] : []),
    { action: "REJECT", label: "Not now" },
  ];
}

export function candidateHeading(candidate: Pick<PreferenceCandidate, "relation">) {
  switch (candidate.relation) {
    case "CONFLICT":
      return "This differs from a saved preference";
    case "REFINE":
      return "Update a saved preference?";
    default:
      return "Remember this preference?";
  }
}

export const categoryLabels: Record<string, string> = {
  density: "Text per slide",
  structure: "Structure",
  examples: "Examples",
  interaction: "Questions and exercises",
  language: "Language",
  visual: "Visual style",
  method: "Teaching method",
  other: "Other",
};
