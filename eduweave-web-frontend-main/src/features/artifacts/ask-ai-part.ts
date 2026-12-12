/*
 * "Ask AI" changes only the part the teacher picked. When the instruction clearly talks about a
 * different part (say the bullets while "Only the diagram" is picked), point that out before they run it.
 */

type Kind = "title" | "diagram" | "notes" | "text";

const KIND_WORDS: Record<Kind, RegExp> = {
  title: /\b(title|heading)s?\b/i,
  diagram: /\b(diagram|figure|chart|arrow|node|picture|image|drawing|graphic)s?\b/i,
  notes: /\b(speaker notes?|notes|script)\b/i,
  text: /\b(bullet|point|paragraph|sentence|wording|text|code|list)s?\b/i,
};

const KIND_LABELS: Record<Kind, string> = {
  title: "the title",
  diagram: "the diagram",
  notes: "the speaker notes",
  text: "the slide text",
};

function kindOfPart(part: string, diagramSlots: string[]): Kind {
  if (part === "title" || part === "notes") {
    return part;
  }
  return diagramSlots.includes(part) ? "diagram" : "text";
}

export type PartMismatch = { mentioned: string; suggestedPart: string };

/** Returns what the instruction seems to be about when it does not match the picked part, else null. */
export function findPartMismatch(
  part: string,
  instruction: string,
  textSlots: string[],
  diagramSlots: string[],
): PartMismatch | null {
  if (part === "all" || !instruction.trim()) {
    return null;
  }
  const picked = kindOfPart(part, diagramSlots);
  if (KIND_WORDS[picked].test(instruction)) {
    return null;
  }
  const mentioned = (Object.keys(KIND_WORDS) as Kind[]).find(
    (kind) => kind !== picked && KIND_WORDS[kind].test(instruction),
  );
  if (!mentioned) {
    return null;
  }
  let suggestedPart = "all";
  if (mentioned === "title" || mentioned === "notes") {
    suggestedPart = mentioned;
  } else if (mentioned === "diagram" && diagramSlots.length === 1) {
    suggestedPart = diagramSlots[0];
  } else if (mentioned === "text" && textSlots.length === 1) {
    suggestedPart = textSlots[0];
  }
  return { mentioned: KIND_LABELS[mentioned], suggestedPart };
}
