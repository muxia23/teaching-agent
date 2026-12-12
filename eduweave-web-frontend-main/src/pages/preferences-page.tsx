import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";

import { FeedbackBlock } from "@/components/app/feedback-block";
import { LoadingBlock } from "@/components/app/loading-block";
import { PageScaffold } from "@/components/app/page-scaffold";
import { StatusBadge } from "@/components/app/status-badge";
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";
import { candidateHeading, categoryLabels } from "@/features/preferences/preference-actions";
import { PreferenceCandidateBody } from "@/features/preferences/preference-candidate-card";
import { getErrorMessage } from "@/services/api/api-error";
import {
  deletePreference,
  getPreferences,
  preferenceQueryKeys,
  updatePreference,
  type TeacherPreference,
} from "@/services/api/preferences-service";

/** Saved preferences grouped by scope: all lessons first, then each course. */
export function groupPreferences(preferences: TeacherPreference[]) {
  const groups = new Map<string, { title: string; items: TeacherPreference[] }>();
  groups.set("", { title: "All lessons", items: [] });
  for (const item of preferences) {
    const key = item.courseId ?? "";
    if (!groups.has(key)) {
      groups.set(key, { title: item.courseName ?? "A course", items: [] });
    }
    groups.get(key)!.items.push(item);
  }
  return [...groups.values()].filter((group) => group.items.length > 0);
}

function PreferenceRow({ preference }: { preference: TeacherPreference }) {
  const queryClient = useQueryClient();
  const [editing, setEditing] = useState(false);
  const [text, setText] = useState(preference.statement);
  const [confirmDelete, setConfirmDelete] = useState(false);
  const done = (overview: Awaited<ReturnType<typeof getPreferences>>) => {
    queryClient.setQueryData(preferenceQueryKeys.overview, overview);
    setEditing(false);
    setConfirmDelete(false);
  };
  const update = useMutation({
    mutationFn: (body: { statement: string; active: boolean }) => updatePreference(preference.id, body),
    onSuccess: done,
  });
  const remove = useMutation({ mutationFn: () => deletePreference(preference.id), onSuccess: done });
  const busy = update.isPending || remove.isPending;
  const error = update.error ?? remove.error;

  return (
    <li className="ew-detail-panel space-y-2">
      <div className="flex flex-wrap items-center gap-2">
        <StatusBadge label={categoryLabels[preference.category] ?? "Other"} tone="info" />
        {!preference.active ? <StatusBadge label="Off" tone="neutral" /> : null}
        {preference.hits > 1 ? (
          <span className="text-xs text-muted-foreground">You asked for this {preference.hits} times</span>
        ) : null}
      </div>
      {editing ? (
        <Textarea
          aria-label="Preference"
          className="min-h-16"
          maxLength={200}
          onChange={(event) => setText(event.target.value)}
          value={text}
        />
      ) : (
        <p className={`break-words ${preference.active ? "" : "text-muted-foreground line-through"}`}>
          {preference.statement}
        </p>
      )}
      {preference.sourceText ? (
        <p className="break-words text-xs text-muted-foreground">From: “{preference.sourceText}”</p>
      ) : null}
      {error ? <FeedbackBlock description={getErrorMessage(error)} title="Could not save" tone="error" /> : null}
      <div className="flex flex-wrap gap-2">
        {editing ? (
          <>
            <Button
              disabled={busy || !text.trim()}
              onClick={() => update.mutate({ statement: text.trim(), active: preference.active })}
              size="sm"
              type="button"
              variant="brand"
            >
              Save
            </Button>
            <Button
              disabled={busy}
              onClick={() => {
                setText(preference.statement);
                setEditing(false);
              }}
              size="sm"
              type="button"
              variant="outline"
            >
              Cancel
            </Button>
          </>
        ) : (
          <>
            <Button disabled={busy} onClick={() => setEditing(true)} size="sm" type="button" variant="outline">
              Edit
            </Button>
            <Button
              disabled={busy}
              onClick={() => update.mutate({ statement: preference.statement, active: !preference.active })}
              size="sm"
              type="button"
              variant="outline"
            >
              {preference.active ? "Turn off" : "Turn on"}
            </Button>
            {confirmDelete ? (
              <Button disabled={busy} onClick={() => remove.mutate()} size="sm" type="button" variant="destructive">
                Delete for good
              </Button>
            ) : (
              <Button disabled={busy} onClick={() => setConfirmDelete(true)} size="sm" type="button" variant="ghost">
                Delete
              </Button>
            )}
          </>
        )}
      </div>
    </li>
  );
}

export function PreferencesPage() {
  const overview = useQuery({ queryKey: preferenceQueryKeys.overview, queryFn: getPreferences });
  const pending = overview.data?.pending ?? [];
  const groups = groupPreferences(overview.data?.preferences ?? []);

  return (
    <PageScaffold sectionClassName="space-y-6">
      <header className="space-y-1">
        <h1 className="text-2xl font-semibold">My preferences</h1>
        <p className="text-sm text-muted-foreground">
          How you like your slides. Preferences that are on are added to every new slide deck and Ask AI
          change. Anything you write for one lesson still wins over them.
        </p>
      </header>
      {overview.isPending ? <LoadingBlock label="Loading preferences..." /> : null}
      {overview.isError ? (
        <FeedbackBlock
          description={getErrorMessage(overview.error)}
          title="Could not load your preferences"
          tone="error"
        />
      ) : null}
      {pending.length > 0 ? (
        <section aria-labelledby="pending-heading" className="space-y-3">
          <h2 className="text-lg font-medium" id="pending-heading">
            Waiting for you
          </h2>
          <ul className="space-y-3">
            {pending.map((candidate) => (
              <li className="ew-detail-panel space-y-2" key={candidate.id}>
                <p className="text-sm font-semibold">
                  {candidateHeading(candidate)}
                  {candidate.courseName ? (
                    <span className="font-normal text-muted-foreground"> · from {candidate.courseName}</span>
                  ) : null}
                </p>
                <PreferenceCandidateBody candidate={candidate} />
              </li>
            ))}
          </ul>
        </section>
      ) : null}
      {overview.isSuccess && groups.length === 0 ? (
        <p className="ew-soft-block text-sm text-muted-foreground">
          Nothing saved yet. When an Ask AI request or your generation requirements sound like something you
          want every time, we will ask whether to remember it.
        </p>
      ) : null}
      {groups.map((group) => (
        <section className="space-y-3" key={group.title}>
          <h2 className="text-lg font-medium">{group.title}</h2>
          <ul className="space-y-3">
            {group.items.map((preference) => (
              <PreferenceRow key={preference.id} preference={preference} />
            ))}
          </ul>
        </section>
      ))}
    </PageScaffold>
  );
}
