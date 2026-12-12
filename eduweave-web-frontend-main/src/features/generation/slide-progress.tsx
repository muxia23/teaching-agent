import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router-dom";

import { FeedbackBlock } from "@/components/app/feedback-block";
import { isApifoxMock, isDemoMode } from "@/lib/env";
import {
  getSlidePreview,
  getSlideProgress,
  type SlideProgress,
  type SlideProgressStatus,
} from "@/services/api/generation-service";

const POLL_MS = 3000;

// Rendered through <img>, so scripts and external fetches inside the SVG never run.
function svgDataUrl(svg: string) {
  return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`;
}

/** "Slides 7 and 12" style list of the slides that still need the teacher. */
export function needsFixLabel(progress: Pick<SlideProgress, "slides">) {
  const numbers = progress.slides.filter((slide) => slide.status === "NEEDS_FIX").map((slide) => slide.slideIndex);
  if (numbers.length === 0) {
    return null;
  }
  if (numbers.length === 1) {
    return `Slide ${numbers[0]}`;
  }
  return `Slides ${numbers.slice(0, -1).join(", ")} and ${numbers[numbers.length - 1]}`;
}

function Thumbnail({
  jobId,
  slide,
}: {
  jobId: string;
  slide: { slideIndex: number; title: string; status: SlideProgressStatus };
}) {
  const written = slide.status !== "PENDING";
  const preview = useQuery({
    queryKey: ["generation-jobs", jobId, "slides", slide.slideIndex, slide.status],
    queryFn: () => getSlidePreview(jobId, slide.slideIndex),
    enabled: written,
    staleTime: Infinity,
  });
  const svg = preview.data?.svg;
  const needsFix = slide.status === "NEEDS_FIX";
  return (
    <li
      className={`overflow-hidden rounded-md border bg-background ${needsFix ? "border-rose-400" : "border-border"}`}
      title={slide.title}
    >
      {written && svg ? (
        <img alt={`Slide ${slide.slideIndex}: ${slide.title}`} className="block aspect-video w-full bg-white" src={svgDataUrl(svg)} />
      ) : (
        <div
          className={`flex aspect-video w-full items-center justify-center p-2 text-center text-[11px] leading-4 text-muted-foreground ${written ? "bg-muted/40" : "animate-pulse bg-muted/60"}`}
        >
          {slide.title}
        </div>
      )}
      <p className={`truncate px-1.5 py-1 text-[11px] ${needsFix ? "font-medium text-rose-700" : "text-muted-foreground"}`}>
        {slide.slideIndex}. {needsFix ? "Needs fixing" : written ? slide.title : "Writing..."}
      </p>
    </li>
  );
}

/**
 * Slides of a deck job as they are written: a count and thumbnails while it runs, and a list of
 * slides that need the teacher once it is done.
 */
export function SlideProgressPanel({
  jobId,
  projectId,
  running,
}: {
  jobId: string;
  projectId: string;
  running: boolean;
}) {
  const progress = useQuery({
    queryKey: ["generation-jobs", jobId, "slides"],
    queryFn: () => getSlideProgress(jobId),
    enabled: !isDemoMode && !isApifoxMock,
    refetchInterval: running ? POLL_MS : false,
  });
  const data = progress.data;
  if (!data) {
    return null;
  }
  const needsFix = needsFixLabel(data);

  if (!running) {
    return needsFix ? (
      <FeedbackBlock
        action={
          <Link className="text-sm font-medium underline" to={`/projects/${projectId}/preview/ppt`}>
            Open the slides editor
          </Link>
        }
        description={`${needsFix} could not be laid out well and ${needsFix.startsWith("Slides") ? "are" : "is"} marked in the slides editor. Rewrite them with Ask AI or edit the text; the other slides are ready.`}
        title="Some slides need fixing"
        tone="error"
      />
    ) : null;
  }

  return (
    <section aria-label="Slides written so far" className="space-y-2">
      <p className="text-xs font-medium text-foreground" role="status">
        {data.total === 0
          ? "Planning the slides..."
          : `Written ${data.written} of ${data.total} slides${needsFix ? ` · ${needsFix} need${needsFix.startsWith("Slides") ? "" : "s"} fixing` : ""}`}
      </p>
      {data.total > 0 ? (
        <ol className="grid grid-cols-3 gap-1.5 sm:grid-cols-4">
          {data.slides.map((slide) => (
            <Thumbnail jobId={jobId} key={slide.slideIndex} slide={slide} />
          ))}
        </ol>
      ) : null}
    </section>
  );
}
