import { ChevronLeft, ChevronRight } from "lucide-react";
import { useEffect, useState } from "react";

import { Button } from "@/components/ui/button";

export type SvgSlidePage = { index: number; svg: string };

/** Parse a COURSEWARE_SVG_PAGES payload: {"pages":[{"index":1,"svg":"<svg…>"}]}. */
export function parseSvgSlidePages(json: string): SvgSlidePage[] {
  const parsed: unknown = JSON.parse(json);
  const pages = (parsed as { pages?: unknown })?.pages;
  if (!Array.isArray(pages)) {
    return [];
  }
  return pages
    .filter(
      (page): page is SvgSlidePage =>
        typeof page === "object" &&
        page !== null &&
        typeof (page as SvgSlidePage).svg === "string" &&
        typeof (page as SvgSlidePage).index === "number",
    )
    .sort((a, b) => a.index - b.index);
}

// Rendered through <img>, so scripts and external fetches inside the SVG never run.
export function svgDataUrl(svg: string) {
  return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`;
}

export function SvgSlideDeck({
  pages,
  title,
  current: controlled,
  onCurrentChange,
}: {
  pages: SvgSlidePage[];
  title: string;
  /** 0-based slide position; pass with onCurrentChange to control the deck from outside. */
  current?: number;
  onCurrentChange?: (position: number) => void;
}) {
  const [internal, setInternal] = useState(0);
  const total = pages.length;
  const isControlled = controlled !== undefined;
  const current = Math.min(Math.max(isControlled ? controlled : internal, 0), Math.max(total - 1, 0));
  const setCurrent = (position: number) => {
    if (isControlled) {
      onCurrentChange?.(position);
    } else {
      setInternal(position);
    }
  };

  useEffect(() => {
    if (!isControlled) {
      setInternal(0);
    }
  }, [pages, isControlled]);

  if (total === 0) {
    return null;
  }

  const page = pages[current];
  const go = (delta: number) => setCurrent(Math.min(Math.max(current + delta, 0), total - 1));

  return (
    <div
      className="space-y-3"
      onKeyDown={(event) => {
        if (event.key === "ArrowRight") go(1);
        if (event.key === "ArrowLeft") go(-1);
      }}
      role="region"
      aria-label={`${title} slide preview`}
      tabIndex={0}
    >
      <div className="overflow-hidden rounded-xl border border-border/80 bg-white">
        <img
          alt={`Slide ${page.index} of ${total}`}
          className="block aspect-video w-full"
          src={svgDataUrl(page.svg)}
        />
      </div>

      <div className="flex items-center justify-between gap-3">
        <Button disabled={current === 0} onClick={() => go(-1)} size="sm" type="button" variant="outline">
          <ChevronLeft aria-hidden className="size-4" />
          Previous
        </Button>
        <span className="text-sm tabular-nums text-muted-foreground">{`${current + 1} / ${total}`}</span>
        <Button disabled={current === total - 1} onClick={() => go(1)} size="sm" type="button" variant="outline">
          Next
          <ChevronRight aria-hidden className="size-4" />
        </Button>
      </div>

      <div className="flex gap-2 overflow-x-auto pb-1">
        {pages.map((item, position) => (
          <button
            key={item.index}
            aria-current={position === current ? "true" : undefined}
            aria-label={`Go to slide ${item.index}`}
            className={
              position === current
                ? "shrink-0 overflow-hidden rounded-md border-2 border-primary"
                : "shrink-0 overflow-hidden rounded-md border border-border/80 opacity-80 hover:opacity-100"
            }
            onClick={() => setCurrent(position)}
            type="button"
          >
            <img alt="" className="block h-[54px] w-24 bg-white" loading="lazy" src={svgDataUrl(item.svg)} />
          </button>
        ))}
      </div>
    </div>
  );
}
