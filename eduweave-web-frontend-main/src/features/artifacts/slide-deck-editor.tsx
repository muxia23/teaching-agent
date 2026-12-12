import { ArrowDown, ArrowUp, Lock, LockOpen, Plus, Redo2, Sparkles, Trash2, Undo2 } from "lucide-react";
import { useEffect, useMemo, useState } from "react";

import { FeedbackBlock } from "@/components/app/feedback-block";
import { StatusBadge } from "@/components/app/status-badge";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { Input } from "@/components/ui/input";
import { SegmentedTabButton, SegmentedTabs } from "@/components/ui/segmented-tabs";
import { Select } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import {
  useDeckDraftMutations,
  useDeckDraftQuery,
  useDeckSettingsQuery,
  useReviseSlideDeckMutation,
  useSaveDeckSettingsMutation,
  useSlideDeckQuery,
} from "@/features/artifacts/queries";
import { findPartMismatch } from "@/features/artifacts/ask-ai-part";
import { usePreferenceSignal } from "@/features/preferences/preference-signal";
import { hasDiagram, slotToText, textToSlot } from "@/features/artifacts/slide-text";
import { parseSvgSlidePages, SvgSlideDeck, type SvgSlidePage } from "@/features/artifacts/svg-slide-deck";
import { getErrorMessage } from "@/services/api/api-error";
import { SlideVersionPicker } from "@/features/artifacts/slide-version-picker";
import type {
  DeckCandidates,
  DeckRevisionInput,
  DeckRevisionResult,
  DeckSlide,
  DeckSlot,
} from "@/services/api/artifacts-service";
import type { ArtifactSummary } from "@/services/api/types";

type Mode = "text" | "ai" | "slides";

const LAYOUT_LABELS: Record<string, string> = {
  cover: "Cover",
  agenda: "Agenda",
  section: "Section",
  content: "Content",
  two_column: "Two columns",
  diagram: "Diagram",
  exercise: "Exercise",
  summary: "Summary",
  closing: "Closing",
};

const SLOT_LABELS: Record<string, string> = {
  subtitle: "Subtitle",
  author: "Author",
  date: "Date",
  items: "Agenda items",
  number: "Section number",
  description: "Description",
  body: "Body",
  left: "Left column",
  right: "Right column",
  diagram: "Diagram",
  caption: "Caption",
  contact: "Contact",
};

function partOptionLabel(part: string) {
  if (part === "all") {
    return "The whole slide";
  }
  if (part === "title") {
    return "Only the title";
  }
  if (part === "notes") {
    return "Only the speaker notes";
  }
  return `Only the ${(SLOT_LABELS[part] ?? part).toLowerCase()}`;
}

const INSERT_LAYOUTS = ["content", "two_column", "diagram", "exercise", "summary", "section"];

type TextDraft = { title: string; notes: string; slots: Record<string, string> };

function changesLabel(count: number) {
  return count === 1 ? "1 unsaved change" : `${count} unsaved changes`;
}

function draftOf(slide: DeckSlide | undefined): TextDraft {
  const slots: Record<string, string> = {};
  for (const [name, slot] of Object.entries(slide?.slots ?? {})) {
    if (!hasDiagram(slot)) {
      slots[name] = slotToText(slot);
    }
  }
  return { title: slide?.title ?? "", notes: slide?.notes ?? "", slots };
}

function slideFromDraft(slide: DeckSlide, draft: TextDraft): DeckSlide {
  const slots: Record<string, DeckSlot> = {};
  for (const [name, slot] of Object.entries(slide.slots ?? {})) {
    if (hasDiagram(slot)) {
      slots[name] = slot;
      continue;
    }
    const next = textToSlot(draft.slots[name] ?? "", slot);
    if (next !== undefined) {
      slots[name] = next;
    }
  }
  return { ...slide, title: draft.title.trim(), notes: draft.notes.trim(), slots };
}

/**
 * Slide preview with slide-level editing: edit text, ask the AI to rewrite a slide, and add,
 * move or delete slides. Changes go into the lesson's draft (kept on the server, with undo) until
 * the teacher saves it as a new version; with auto-save on, every change is a new version.
 */
export function SlideDeckEditor({
  projectId,
  pagesArtifact,
  versionArtifactIds,
  pages,
  title,
  current,
  onCurrentChange,
  onRevised,
  notice,
  onNotice,
  onOpenVersion,
}: {
  projectId: string;
  pagesArtifact: ArtifactSummary;
  /** Every file of the version on screen, to tell whether the draft belongs to it. */
  versionArtifactIds: string[];
  pages: SvgSlidePage[];
  title: string;
  current: number;
  onCurrentChange: (position: number) => void;
  onRevised: (result: DeckRevisionResult, focus: number) => Promise<void> | void;
  /** Kept by the page: the editor remounts when the new version loads. */
  notice: string | null;
  onNotice: (notice: string | null) => void;
  /** Shows the version a draft was started from. */
  onOpenVersion: (artifactId: string) => void;
}) {
  const deckQuery = useSlideDeckQuery(pagesArtifact.id);
  const draftQuery = useDeckDraftQuery(projectId);
  const reviseMutation = useReviseSlideDeckMutation();
  const draftMutations = useDeckDraftMutations(projectId);
  const reportPreference = usePreferenceSignal();
  const settingsQuery = useDeckSettingsQuery(projectId);
  const saveSettings = useSaveDeckSettingsMutation(projectId);
  const autoSave = settingsQuery.data?.autoSave ?? false;
  const [confirmDiscard, setConfirmDiscard] = useState(false);
  const [mode, setMode] = useState<Mode>("text");
  const [draft, setDraft] = useState<TextDraft>(draftOf(undefined));
  const [instruction, setInstruction] = useState("");
  const [part, setPart] = useState("all");
  const [versions, setVersions] = useState<{ candidates: DeckCandidates; instruction: string } | null>(null);
  const [newSlideInstruction, setNewSlideInstruction] = useState("");
  const [newSlideLayout, setNewSlideLayout] = useState("content");
  const [confirmDelete, setConfirmDelete] = useState(false);

  const deckDraft = draftQuery.data ?? null;
  const hasChanges = (deckDraft?.changeCount ?? 0) > 0;
  const draftHere = deckDraft !== null && versionArtifactIds.includes(deckDraft.baseArtifactId);
  const draftElsewhere = deckDraft !== null && !draftHere && hasChanges;
  const draftDeck = draftHere ? deckDraft.deck : null;
  const slides = (draftDeck ? draftDeck.slides : deckQuery.data?.slides) ?? [];
  const previewPages = useMemo(
    () => (draftHere && deckDraft.pages ? parseSvgSlidePages(JSON.stringify(deckDraft.pages)) : pages),
    [draftHere, deckDraft, pages],
  );
  const position = Math.min(current, Math.max(slides.length - 1, 0));
  const slide = slides[position];
  const slideNumber = position + 1;
  const busy =
    reviseMutation.isPending ||
    draftMutations.change.isPending ||
    draftMutations.candidates.isPending ||
    draftMutations.undo.isPending ||
    draftMutations.redo.isPending ||
    draftMutations.save.isPending ||
    draftMutations.discard.isPending;
  const saveEachChange = autoSave && !hasChanges;
  const allMutations = [
    reviseMutation,
    draftMutations.change,
    draftMutations.candidates,
    draftMutations.undo,
    draftMutations.redo,
    draftMutations.save,
    draftMutations.discard,
    saveSettings,
  ];
  const failed = allMutations.find((mutation) => mutation.isError);
  const savedDraft = useMemo(() => draftOf(slide), [slide]);
  const dirty = JSON.stringify(draft) !== JSON.stringify(savedDraft);

  useEffect(() => {
    setDraft(savedDraft);
    setConfirmDelete(false);
    setPart("all");
  }, [savedDraft]);

  // Versions belong to the slide they were written for.
  useEffect(() => {
    setVersions(null);
  }, [slideNumber]);

  // The draft is kept on the server, but leaving with changes unsaved should still be a choice.
  const unsaved = hasChanges || dirty;
  useEffect(() => {
    if (!unsaved) {
      return;
    }
    const warn = (event: BeforeUnloadEvent) => {
      event.preventDefault();
    };
    window.addEventListener("beforeunload", warn);
    return () => window.removeEventListener("beforeunload", warn);
  }, [unsaved]);

  function resetMutations() {
    allMutations.forEach((mutation) => mutation.reset());
  }

  async function apply(change: DeckRevisionInput, focus: number, done: string) {
    onNotice(null);
    resetMutations();
    const clean = (warnings: string[]) => warnings.filter((item) => !item.includes("mock provider"));
    await applyChange(change, focus, done, clean);
    // Ask AI wording may show a lasting preference; checked in the background after the change worked.
    if ("instruction" in change && change.instruction) {
      reportPreference(projectId, change.instruction, "revision");
    }
  }

  async function applyChange(
    change: DeckRevisionInput,
    focus: number,
    done: string,
    clean: (warnings: string[]) => string[],
  ) {
    if (saveEachChange) {
      if (deckDraft) {
        // only undone steps are left; they would never apply to the new version
        await draftMutations.discard.mutateAsync();
      }
      const result = await reviseMutation.mutateAsync({ projectId, baseArtifactId: pagesArtifact.id, change });
      clearInputs();
      const warnings = clean(result.warnings);
      onNotice([`${done} Saved as a new version.`, ...warnings].join(" "));
      await onRevised(result, focus);
      return;
    }
    const next = await draftMutations.change.mutateAsync({ baseArtifactId: pagesArtifact.id, change });
    clearInputs();
    onCurrentChange(Math.min(focus, (next.deck?.slides.length ?? 1) - 1));
    onNotice([`${done} Not saved yet.`, ...clean(next.warnings)].join(" "));
  }

  /** Asks for versions of this slide; the teacher then picks one (or keeps the slide). */
  async function askForVersions() {
    onNotice(null);
    resetMutations();
    const asked = instruction.trim();
    const candidates = await draftMutations.candidates.mutateAsync({
      baseArtifactId: pagesArtifact.id,
      index: slideNumber,
      instruction: asked,
      part,
    });
    setVersions({ candidates, instruction: asked });
  }

  async function chooseVersion(choice: number) {
    if (!versions) {
      return;
    }
    const { candidates, instruction: asked } = versions;
    const done =
      choice === candidates.recommended && candidates.options.length > 1
        ? `Used the AI's recommended version on slide ${candidates.index}.`
        : `Used version ${choice + 1} on slide ${candidates.index}.`;
    const option = candidates.options[choice];
    // a one-part version is applied as its Patch.v1, so the backend re-checks version, locks and hashes
    await apply(
      option.patch
        ? { operation: "patch", index: candidates.index, patch: option.patch, instruction: asked }
        : { operation: "choose", index: candidates.index, slide: option.slide, instruction: asked },
      candidates.index - 1,
      done,
    );
    setVersions(null);
  }

  function clearInputs() {
    setInstruction("");
    setNewSlideInstruction("");
    setConfirmDelete(false);
  }

  async function undo() {
    onNotice(null);
    resetMutations();
    const next = await draftMutations.undo.mutateAsync();
    const count = next.deck?.slides.length ?? deckQuery.data?.slides.length ?? 1;
    onCurrentChange(Math.min(current, count - 1));
    onNotice(
      next.changeCount
        ? `Undid the last change. ${changesLabel(next.changeCount)}.`
        : "Undid the last change. No unsaved changes left; Redo brings it back.",
    );
  }

  async function redo() {
    onNotice(null);
    resetMutations();
    const next = await draftMutations.redo.mutateAsync();
    onCurrentChange(Math.min(current, (next.deck?.slides.length ?? 1) - 1));
    onNotice(`Redid: ${next.lastChange ?? "the change"}. ${changesLabel(next.changeCount)}.`);
  }

  function changeAutoSave(value: boolean) {
    resetMutations();
    saveSettings.mutate(value);
    if (value && deckDraft && !hasChanges) {
      void draftMutations.discard.mutateAsync().catch(() => undefined);
    }
  }

  async function saveDraft() {
    onNotice(null);
    resetMutations();
    const result = await draftMutations.save.mutateAsync();
    onNotice("Saved your changes as a new version.");
    await onRevised(result, position);
  }

  async function discardDraft() {
    onNotice(null);
    resetMutations();
    await draftMutations.discard.mutateAsync();
    setConfirmDiscard(false);
    onCurrentChange(Math.min(current, Math.max((deckQuery.data?.slides.length ?? 1) - 1, 0)));
    onNotice("Discarded the unsaved changes.");
  }

  const runAction = (action: () => Promise<void>) => {
    void action().catch(() => undefined);
  };

  const run = (change: DeckRevisionInput, focus: number, done: string) => {
    void apply(change, focus, done).catch(() => undefined);
  };

  const editableSlots = slide
    ? Object.keys(slide.slots ?? {}).filter((name) => !hasDiagram(slide.slots[name]))
    : [];
  const diagramSlots = slide ? Object.keys(slide.slots ?? {}).filter((name) => hasDiagram(slide.slots[name])) : [];
  const partMismatch = findPartMismatch(part, instruction, editableSlots, diagramSlots);
  const partLocked =
    part === "all"
      ? Boolean(slide?.locked)
      : Boolean(slide?.locked) ||
        (slide?.lockedParts ?? []).includes(part === "title" || part === "notes" ? part : `slots.${part}`);

  return (
    <div className="space-y-4">
      {draftHere ? (
        <div
          aria-label="Unsaved changes"
          className="ew-detail-panel flex flex-wrap items-center justify-between gap-3"
        >
          <div className="min-w-0 space-y-1">
            <div className="flex flex-wrap items-center gap-2">
              <StatusBadge label="Draft" tone={hasChanges ? "warning" : "neutral"} />
              <p className="text-sm font-medium text-foreground">
                {hasChanges ? changesLabel(deckDraft.changeCount) : "No unsaved changes"}
              </p>
            </div>
            <p className="text-sm text-muted-foreground">
              {deckDraft.lastChange
                ? `Last change: ${deckDraft.lastChange}. Kept as a draft until you save.`
                : `Everything was undone. Redo brings back: ${deckDraft.nextRedo ?? "the last change"}.`}
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            <Button
              disabled={busy || !deckDraft.canUndo}
              onClick={() => runAction(undo)}
              size="sm"
              title={deckDraft.lastChange ? `Undo: ${deckDraft.lastChange}` : undefined}
              type="button"
              variant="outline"
            >
              <Undo2 aria-hidden className="size-4" />
              Undo
            </Button>
            <Button
              disabled={busy || !deckDraft.canRedo}
              onClick={() => runAction(redo)}
              size="sm"
              title={deckDraft.nextRedo ? `Redo: ${deckDraft.nextRedo}` : undefined}
              type="button"
              variant="outline"
            >
              <Redo2 aria-hidden className="size-4" />
              Redo
            </Button>
            {!hasChanges ? null : confirmDiscard ? (
              <>
                <Button disabled={busy} onClick={() => runAction(discardDraft)} size="sm" type="button" variant="destructive">
                  Discard all changes
                </Button>
                <Button disabled={busy} onClick={() => setConfirmDiscard(false)} size="sm" type="button" variant="ghost">
                  Keep them
                </Button>
              </>
            ) : (
              <Button disabled={busy} onClick={() => setConfirmDiscard(true)} size="sm" type="button" variant="outline">
                Discard changes
              </Button>
            )}
            <Button disabled={busy || !hasChanges} onClick={() => runAction(saveDraft)} size="sm" type="button">
              {draftMutations.save.isPending ? "Saving..." : "Save as new version"}
            </Button>
          </div>
        </div>
      ) : null}

      {draftElsewhere ? (
        <FeedbackBlock
          action={
            <div className="flex flex-wrap gap-2">
              <Button onClick={() => onOpenVersion(deckDraft.baseArtifactId)} size="sm" type="button" variant="outline">
                Go to the unsaved changes
              </Button>
              {confirmDiscard ? (
                <Button disabled={busy} onClick={() => runAction(discardDraft)} size="sm" type="button" variant="destructive">
                  Discard them
                </Button>
              ) : (
                <Button disabled={busy} onClick={() => setConfirmDiscard(true)} size="sm" type="button" variant="ghost">
                  Discard them...
                </Button>
              )}
            </div>
          }
          description={`${changesLabel(deckDraft.changeCount)} on another version of these slides. Save or discard them before editing this version.`}
          title="You have unsaved slide changes"
          tone="info"
        />
      ) : null}

      <SvgSlideDeck current={current} onCurrentChange={onCurrentChange} pages={previewPages} title={title} />

      {deckQuery.isError ? (
        <FeedbackBlock
          description={getErrorMessage(deckQuery.error)}
          title="This version cannot be edited here"
          tone="info"
        />
      ) : null}

      {slide && !draftElsewhere && slides.some((item) => item.needsFix) ? (
        <div aria-label="Slides that need fixing" className="flex flex-wrap items-center gap-2 rounded-md border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-800">
          <span>Could not be laid out well:</span>
          {slides.map((item, position) =>
            item.needsFix ? (
              <Button
                key={item.index}
                onClick={() => onCurrentChange(position)}
                size="xs"
                type="button"
                variant="outline"
              >
                {`Slide ${position + 1}`}
              </Button>
            ) : null,
          )}
        </div>
      ) : null}

      {slide && !draftElsewhere ? (
        <div className="ew-soft-block space-y-4" aria-label="Edit slides">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="min-w-0">
              <p className="text-sm font-medium text-foreground">
                {`Slide ${slideNumber} of ${slides.length}`}
                <span className="ml-2 text-muted-foreground">{LAYOUT_LABELS[slide.layout] ?? slide.layout}</span>
                {slide.needsFix ? (
                  <span className="ml-2 rounded bg-rose-100 px-1.5 py-0.5 text-xs font-medium text-rose-700">
                    Needs fixing: rewrite it with Ask AI or edit the text
                  </span>
                ) : null}
              </p>
              <p className="truncate text-sm text-muted-foreground">{slide.title}</p>
            </div>
            <SegmentedTabs>
              <SegmentedTabButton active={mode === "text"} label="Edit text" onClick={() => setMode("text")} />
              <SegmentedTabButton active={mode === "ai"} label="Ask AI" onClick={() => setMode("ai")} />
              <SegmentedTabButton active={mode === "slides"} label="Add, move, delete" onClick={() => setMode("slides")} />
            </SegmentedTabs>
          </div>

          {mode === "text" ? (
            <div className="space-y-3">
              <label className="block space-y-1.5">
                <span className="text-sm font-medium text-foreground">Title</span>
                <Input
                  disabled={busy}
                  onChange={(event) => setDraft({ ...draft, title: event.target.value })}
                  value={draft.title}
                />
              </label>
              {editableSlots.map((name) => (
                <label key={name} className="block space-y-1.5">
                  <span className="text-sm font-medium text-foreground">{SLOT_LABELS[name] ?? name}</span>
                  <Textarea
                    className="min-h-28 bg-background font-mono text-sm"
                    disabled={busy}
                    rows={Math.min(Math.max((draft.slots[name] ?? "").split("\n").length + 1, 4), 18)}
                    onChange={(event) => setDraft({ ...draft, slots: { ...draft.slots, [name]: event.target.value } })}
                    value={draft.slots[name] ?? ""}
                  />
                </label>
              ))}
              {diagramSlots.length ? (
                <p className="text-sm text-muted-foreground">
                  The diagram is drawn by the AI. To change it, use Ask AI, for example “add the delete step to the
                  diagram”.
                </p>
              ) : null}
              <label className="block space-y-1.5">
                <span className="text-sm font-medium text-foreground">Speaker notes</span>
                <Textarea
                  className="min-h-20 bg-background"
                  disabled={busy}
                  onChange={(event) => setDraft({ ...draft, notes: event.target.value })}
                  value={draft.notes}
                />
              </label>
              <p className="text-xs leading-5 text-muted-foreground">
                “- ” starts a bullet, two spaces and “- ” a sub-bullet, “## ” a small heading, and ``` fences code. A
                blank line starts a new block.
              </p>
              <div className="flex flex-wrap gap-2">
                <Button
                  disabled={busy || !dirty || !draft.title.trim()}
                  onClick={() =>
                    run(
                      { operation: "edit", index: slideNumber, slide: slideFromDraft(slide, draft) },
                      position,
                      `Updated slide ${slideNumber}.`,
                    )
                  }
                  size="sm"
                  type="button"
                >
                  {busy ? "Applying..." : saveEachChange ? "Save as new version" : "Apply changes"}
                </Button>
                <Button disabled={busy || !dirty} onClick={() => setDraft(savedDraft)} size="sm" type="button" variant="outline">
                  Discard changes
                </Button>
              </div>
            </div>
          ) : null}

          {mode === "ai" && versions ? (
            <SlideVersionPicker
              busy={busy}
              candidates={versions.candidates}
              onCancel={() => setVersions(null)}
              onChoose={(choice) => runAction(() => chooseVersion(choice))}
              slideNumber={slideNumber}
            />
          ) : null}

          {mode === "ai" && !versions ? (
            <div className="space-y-3">
              <label className="block space-y-1.5">
                <span className="text-sm font-medium text-foreground">Part to change</span>
                <Select disabled={busy} onChange={(event) => setPart(event.target.value)} value={part}>
                  <option value="all">The whole slide</option>
                  <option value="title">Only the title</option>
                  {Object.keys(slide.slots ?? {}).map((name) => (
                    <option key={name} value={name}>{partOptionLabel(name)}</option>
                  ))}
                  <option value="notes">Only the speaker notes</option>
                </Select>
              </label>
              <div className="flex flex-wrap items-center gap-2">
                <Button
                  disabled={busy}
                  onClick={() =>
                    runAction(() =>
                      apply(
                        {
                          operation: partLocked ? "unlock" : "lock",
                          index: slideNumber,
                          ...(part === "all" ? {} : { part }),
                        },
                        slideNumber - 1,
                        `${partLocked ? "Unlocked" : "Locked"} ${part === "all" ? "slide" : partOptionLabel(part).toLowerCase()} on slide ${slideNumber}.`,
                      ),
                    )
                  }
                  size="sm"
                  type="button"
                  variant="ghost"
                >
                  {partLocked ? <LockOpen aria-hidden className="size-4" /> : <Lock aria-hidden className="size-4" />}
                  {partLocked ? "Unlock" : "Lock"} {part === "all" ? "this slide" : "this part"}
                </Button>
                {partLocked ? (
                  <span className="text-xs text-muted-foreground">Locked: the AI will not change it.</span>
                ) : null}
              </div>
              <p className="text-xs leading-5 text-muted-foreground">
                The AI works from the materials chosen for this lesson and the rest of the deck. When you pick one part,
                everything else on the slide stays exactly as it is.
              </p>
              <label className="block space-y-1.5">
                <span className="text-sm font-medium text-foreground">{`What should change on slide ${slideNumber}?`}</span>
                <Textarea
                  className="min-h-24 bg-background"
                  disabled={busy}
                  onChange={(event) => setInstruction(event.target.value)}
                  placeholder="For example: use a student course-selection system as the example; make the bullets shorter; add the delete step to the diagram."
                  value={instruction}
                />
              </label>
              {partMismatch ? (
                <FeedbackBlock
                  action={
                    <Button
                      disabled={busy}
                      onClick={() => setPart(partMismatch.suggestedPart)}
                      size="sm"
                      type="button"
                      variant="outline"
                    >
                      {`Switch to: ${partOptionLabel(partMismatch.suggestedPart)}`}
                    </Button>
                  }
                  description={`This sounds like a change to ${partMismatch.mentioned}, but the part to change is "${partOptionLabel(part)}".`}
                  title="Check the part to change"
                />
              ) : null}
              <Button
                disabled={busy || !instruction.trim()}
                onClick={() => runAction(askForVersions)}
                size="sm"
                type="button"
              >
                <Sparkles aria-hidden className="size-4" />
                {draftMutations.candidates.isPending ? "Writing 3 versions... about a minute" : "Rewrite this slide"}
              </Button>
            </div>
          ) : null}

          {mode === "slides" ? (
            <div className="space-y-4">
              <div className="space-y-2">
                <p className="text-sm font-medium text-foreground">{`Add a slide after slide ${slideNumber}`}</p>
                <div className="flex flex-wrap gap-2">
                  <Select
                    aria-label="Layout of the new slide"
                    disabled={busy}
                    onChange={(event) => setNewSlideLayout(event.target.value)}
                    value={newSlideLayout}
                  >
                    {INSERT_LAYOUTS.map((layout) => (
                      <option key={layout} value={layout}>
                        {LAYOUT_LABELS[layout]}
                      </option>
                    ))}
                  </Select>
                </div>
                <Textarea
                  className="min-h-20 bg-background"
                  disabled={busy}
                  onChange={(event) => setNewSlideInstruction(event.target.value)}
                  placeholder="What should the new slide cover? For example: compare adjacency lists with adjacency matrices."
                  value={newSlideInstruction}
                />
                <Button
                  disabled={busy || !newSlideInstruction.trim()}
                  onClick={() =>
                    run(
                      {
                        operation: "insert",
                        index: slideNumber,
                        layout: newSlideLayout,
                        instruction: newSlideInstruction.trim(),
                      },
                      position + 1,
                      `Added slide ${slideNumber + 1}.`,
                    )
                  }
                  size="sm"
                  type="button"
                >
                  <Plus aria-hidden className="size-4" />
                  {busy ? "Writing the slide... about 20 seconds" : "Add slide"}
                </Button>
              </div>

              <div className="flex flex-wrap gap-2 border-t border-border/70 pt-4">
                <Button
                  disabled={busy || slideNumber === 1}
                  onClick={() =>
                    run({ operation: "move", index: slideNumber, toIndex: slideNumber - 1 }, position - 1,
                      `Moved the slide to position ${slideNumber - 1}.`)
                  }
                  size="sm"
                  type="button"
                  variant="outline"
                >
                  <ArrowUp aria-hidden className="size-4" />
                  Move earlier
                </Button>
                <Button
                  disabled={busy || slideNumber === slides.length}
                  onClick={() =>
                    run({ operation: "move", index: slideNumber, toIndex: slideNumber + 1 }, position + 1,
                      `Moved the slide to position ${slideNumber + 1}.`)
                  }
                  size="sm"
                  type="button"
                  variant="outline"
                >
                  <ArrowDown aria-hidden className="size-4" />
                  Move later
                </Button>
                {confirmDelete ? (
                  <>
                    <Button
                      disabled={busy}
                      onClick={() =>
                        run({ operation: "delete", index: slideNumber }, Math.max(position - 1, 0),
                          `Deleted slide ${slideNumber}.`)
                      }
                      size="sm"
                      type="button"
                      variant="destructive"
                    >
                      {`Delete slide ${slideNumber}`}
                    </Button>
                    <Button disabled={busy} onClick={() => setConfirmDelete(false)} size="sm" type="button" variant="ghost">
                      Keep it
                    </Button>
                  </>
                ) : (
                  <Button
                    disabled={busy || slides.length === 1}
                    onClick={() => setConfirmDelete(true)}
                    size="sm"
                    type="button"
                    variant="outline"
                  >
                    <Trash2 aria-hidden className="size-4" />
                    Delete slide
                  </Button>
                )}
              </div>
            </div>
          ) : null}

          {failed ? (
            <FeedbackBlock description={getErrorMessage(failed.error)} title="That did not work" tone="error" />
          ) : null}
          {notice && !failed ? <FeedbackBlock description={notice} title="Done" tone="success" /> : null}

          <label className="flex items-start gap-2 border-t border-border/70 pt-3 text-sm">
            <Checkbox
              checked={autoSave}
              className="mt-0.5"
              disabled={busy || hasChanges || !settingsQuery.isSuccess}
              onCheckedChange={(value) => changeAutoSave(value === true)}
            />
            <span>
              <span className="font-medium text-foreground">Save every change as a new version</span>
              <span className="block text-muted-foreground">
                {hasChanges
                  ? "Save or discard the unsaved changes first."
                  : "Off: changes wait in a draft until you save them, and you can undo them."}
              </span>
            </span>
          </label>
        </div>
      ) : null}
    </div>
  );
}
