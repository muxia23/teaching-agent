import { useMutation, useQueryClient } from "@tanstack/react-query";
import { X } from "lucide-react";
import { Link } from "react-router-dom";

import { FeedbackBlock } from "@/components/app/feedback-block";
import { Button } from "@/components/ui/button";
import { candidateButtons, candidateHeading } from "@/features/preferences/preference-actions";
import { hidePreferenceSuggestion, useShownPreferenceSuggestion } from "@/features/preferences/preference-signal";
import { getErrorMessage } from "@/services/api/api-error";
import {
  preferenceQueryKeys,
  resolvePreferenceCandidate,
  type CandidateAction,
  type PreferenceCandidate,
} from "@/services/api/preferences-service";

/** The question for one suggestion: what was heard, what it clashes with, and the teacher's choices. */
export function PreferenceCandidateBody({
  candidate,
  onDone,
}: {
  candidate: PreferenceCandidate;
  onDone?: () => void;
}) {
  const queryClient = useQueryClient();
  const resolve = useMutation({
    mutationFn: (action: CandidateAction) => resolvePreferenceCandidate(candidate.id, action),
    onSuccess: (overview) => {
      queryClient.setQueryData(preferenceQueryKeys.overview, overview);
      onDone?.();
    },
  });
  const course = candidate.courseName ?? "this course";

  return (
    <div className="space-y-3">
      {candidate.related ? (
        <div className="grid gap-2 text-sm sm:grid-cols-2">
          <div className="rounded-md border border-border bg-muted/50 p-2">
            <p className="text-xs text-muted-foreground">
              Saved{candidate.related.courseId ? ` for ${candidate.related.courseName ?? "a course"}` : " for all lessons"}
            </p>
            <p className="break-words">{candidate.related.statement}</p>
          </div>
          <div className="rounded-md border border-primary/40 p-2">
            <p className="text-xs text-muted-foreground">New</p>
            <p className="break-words font-medium">{candidate.statement}</p>
          </div>
        </div>
      ) : (
        <p className="break-words text-sm font-medium">{candidate.statement}</p>
      )}
      {candidate.sourceText ? (
        <p className="break-words text-xs text-muted-foreground">You wrote: “{candidate.sourceText}”</p>
      ) : null}
      {resolve.isError ? (
        <FeedbackBlock description={getErrorMessage(resolve.error)} title="Could not save your answer" tone="error" />
      ) : null}
      <div className="flex flex-wrap gap-2">
        {candidateButtons(candidate).map((button) => (
          <Button
            disabled={resolve.isPending}
            key={button.action}
            onClick={() => resolve.mutate(button.action)}
            size="sm"
            title={button.action === "ACCEPT_COURSE" ? `Applies to ${course} only` : undefined}
            type="button"
            variant={button.primary ? "brand" : "outline"}
          >
            {button.label}
          </Button>
        ))}
      </div>
    </div>
  );
}

/** Corner card shown right after the teacher's words suggested a lasting preference. */
export function PreferenceSuggestionCard() {
  const candidate = useShownPreferenceSuggestion();
  if (!candidate) {
    return null;
  }
  return (
    <aside
      aria-label="Preference suggestion"
      className="fixed bottom-4 right-4 z-40 w-[min(26rem,calc(100vw-2rem))] space-y-3 rounded-[10px] border border-border bg-background p-4 shadow-[0_12px_28px_rgba(15,23,42,0.16)]"
    >
      <div className="flex items-start justify-between gap-2">
        <h2 className="text-sm font-semibold">{candidateHeading(candidate)}</h2>
        <button
          aria-label="Decide later"
          className="rounded p-1 text-muted-foreground hover:bg-muted"
          onClick={hidePreferenceSuggestion}
          type="button"
        >
          <X aria-hidden className="size-4" />
        </button>
      </div>
      <PreferenceCandidateBody candidate={candidate} key={candidate.id} onDone={hidePreferenceSuggestion} />
      <p className="text-xs text-muted-foreground">
        Saved preferences are added to future slide prompts. Close this to decide later in{" "}
        <Link className="underline" onClick={hidePreferenceSuggestion} to="/preferences">
          My preferences
        </Link>
        .
      </p>
    </aside>
  );
}
