import { Sparkles } from "lucide-react";
import { useState } from "react";

import { Button } from "@/components/ui/button";
import { svgDataUrl } from "@/features/artifacts/svg-slide-deck";
import type { DeckCandidates } from "@/services/api/artifacts-service";

/**
 * The versions the AI wrote for an Ask AI request. The teacher looks at each one full size and picks
 * one; the version the ranking model scored best is marked “AI recommended” and shown first. Nothing
 * changes on the slide until a pick.
 */
export function SlideVersionPicker({
  candidates,
  slideNumber,
  busy,
  onChoose,
  onCancel,
}: {
  candidates: DeckCandidates;
  slideNumber: number;
  busy: boolean;
  onChoose: (position: number) => void;
  onCancel: () => void;
}) {
  const count = candidates.options.length;
  const [shown, setShown] = useState(candidates.recommended);
  const option = candidates.options[shown];
  const isRecommended = (position: number) => position === candidates.recommended && count > 1;

  return (
    <div aria-label="Choose a version" className="space-y-3">
      <div className="space-y-1">
        <p className="text-sm font-medium text-foreground">{`Choose a version for slide ${slideNumber}`}</p>
        <p className="text-sm text-muted-foreground">
          {count > 1
            ? `The AI wrote ${count} versions. “AI recommended” marks the one that fits your request and saved preferences best.`
            : "The AI wrote one version."}
        </p>
        {candidates.warnings.map((warning) => (
          <p key={warning} className="text-sm text-muted-foreground">
            {warning}
          </p>
        ))}
      </div>

      {count > 1 ? (
        <div aria-label="Versions" className="flex flex-wrap gap-2" role="tablist">
          {candidates.options.map((_, position) => (
            <Button
              key={position}
              aria-selected={position === shown}
              disabled={busy}
              onClick={() => setShown(position)}
              role="tab"
              size="sm"
              type="button"
              variant={position === shown ? "default" : "outline"}
            >
              {`Version ${position + 1}`}
              {isRecommended(position) ? (
                <span className="inline-flex items-center gap-1 text-xs font-medium">
                  <Sparkles aria-hidden className="size-3" />
                  AI recommended
                </span>
              ) : null}
            </Button>
          ))}
        </div>
      ) : null}

      <div
        aria-label={`Version ${shown + 1}${isRecommended(shown) ? ", AI recommended" : ""}`}
        className={
          isRecommended(shown)
            ? "space-y-2 rounded-lg border-2 border-primary bg-background p-2"
            : "space-y-2 rounded-lg border border-border/80 bg-background p-2"
        }
        role="tabpanel"
      >
        {option.svg ? (
          <div className="overflow-hidden rounded-md border border-border/80 bg-white">
            <img
              alt={`Version ${shown + 1} of slide ${slideNumber}`}
              className="block aspect-video w-full"
              src={svgDataUrl(option.svg)}
            />
          </div>
        ) : (
          <p className="text-sm text-muted-foreground">{option.slide.title}</p>
        )}
        {option.score !== null ? (
          <p className="text-xs tabular-nums text-muted-foreground">{`Fit to your request: ${option.score}/100`}</p>
        ) : null}
      </div>

      <div className="flex flex-wrap gap-2">
        <Button disabled={busy} onClick={() => onChoose(shown)} size="sm" type="button">
          {`Use version ${shown + 1}`}
        </Button>
        <Button disabled={busy} onClick={onCancel} size="sm" type="button" variant="ghost">
          Keep the slide as it is
        </Button>
      </div>
    </div>
  );
}
