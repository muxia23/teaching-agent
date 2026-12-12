import type { DeckBlock, DeckSlot } from "@/services/api/artifacts-service";

/*
 * A slide slot is edited as plain text with a few markers:
 *   ## Heading        a sub-heading
 *   - item            a bullet;  "  - item" (indented) is a sub-bullet
 *   ```java … ```     a code block
 *   anything else     a paragraph (a blank line starts a new block)
 */

type BulletItem = string | { text: string; items?: string[] };

function blocksOf(slot: DeckSlot | undefined): DeckBlock[] {
  if (slot === undefined || slot === null) {
    return [];
  }
  if (typeof slot === "string") {
    return slot.trim() ? [{ type: "paragraph", text: slot }] : [];
  }
  if (Array.isArray(slot)) {
    return [{ type: "bullets", items: slot }];
  }
  if (Array.isArray(slot.blocks)) {
    return slot.blocks;
  }
  return typeof slot.text === "string" && slot.text.trim() ? [{ type: "paragraph", text: slot.text }] : [];
}

export function hasDiagram(slot: DeckSlot | undefined): boolean {
  return blocksOf(slot).some((block) => block.type === "svg");
}

export function slotToText(slot: DeckSlot | undefined): string {
  if (typeof slot === "string") {
    return slot;
  }
  return blocksOf(slot)
    .filter((block) => block.type !== "svg")
    .map((block) => {
      switch (block.type) {
        case "heading":
          return `## ${block.text}`;
        case "paragraph":
          return block.text;
        case "bullets":
          return block.items
            .map((item) =>
              typeof item === "string"
                ? `- ${item}`
                : [`- ${item.text}`, ...(item.items ?? []).map((sub) => `  - ${sub}`)].join("\n"),
            )
            .join("\n");
        case "code":
          return `\`\`\`${block.language ?? ""}\n${block.code}\n\`\`\``;
        default:
          return "";
      }
    })
    .join("\n\n");
}

/** Parses edited text back into a slot; `undefined` means the slot was emptied. */
export function textToSlot(text: string, original: DeckSlot | undefined): DeckSlot | undefined {
  if (!text.trim()) {
    return undefined;
  }
  if (typeof original === "string" && !/^(##\s|-\s|\s+-\s|```)/m.test(text)) {
    return text.trim();
  }

  const blocks: DeckBlock[] = [];
  let paragraph: string[] = [];
  let bullets: BulletItem[] | null = null;
  let code: { language?: string; lines: string[] } | null = null;

  const flush = () => {
    if (paragraph.length) {
      blocks.push({ type: "paragraph", text: paragraph.join(" ") });
      paragraph = [];
    }
    if (bullets) {
      blocks.push({ type: "bullets", items: bullets });
      bullets = null;
    }
  };

  for (const raw of text.split("\n")) {
    if (code) {
      if (raw.trim().startsWith("```")) {
        blocks.push(code.language ? { type: "code", language: code.language, code: code.lines.join("\n") }
          : { type: "code", code: code.lines.join("\n") });
        code = null;
      } else {
        code.lines.push(raw);
      }
      continue;
    }
    const line = raw.trimEnd();
    if (line.trim().startsWith("```")) {
      flush();
      const language = line.trim().slice(3).trim();
      code = { language: language || undefined, lines: [] };
      continue;
    }
    if (!line.trim()) {
      flush();
      continue;
    }
    const sub = /^\s{2,}-\s+(.*)$/.exec(line);
    if (sub && bullets && bullets.length) {
      const last = bullets[bullets.length - 1];
      const parent = typeof last === "string" ? { text: last, items: [] as string[] } : { ...last, items: [...(last.items ?? [])] };
      parent.items.push(sub[1].trim());
      bullets[bullets.length - 1] = parent;
      continue;
    }
    const bullet = /^\s*-\s+(.*)$/.exec(line);
    if (bullet) {
      if (paragraph.length) {
        flush();
      }
      bullets = bullets ?? [];
      bullets.push(bullet[1].trim());
      continue;
    }
    const heading = /^##\s+(.*)$/.exec(line.trim());
    if (heading) {
      flush();
      blocks.push({ type: "heading", text: heading[1].trim() });
      continue;
    }
    if (bullets) {
      flush();
    }
    paragraph.push(line.trim());
  }
  if (code) {
    blocks.push({ type: "code", code: code.lines.join("\n") });
  }
  flush();
  return { blocks };
}
