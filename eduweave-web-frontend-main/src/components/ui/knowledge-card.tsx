import { File, MoreVertical } from "lucide-react";
import { Link } from "react-router-dom";

import { countLabel } from "@/lib/format";
import { cn } from "@/lib/utils";

type KnowledgeCardProps = {
  title: string;
  excerpt: string;
  fileCount: number;
  updatedLabel: string;
  to: string;
  className?: string;
};

const baseCardClassName =
  "ew-hover-lift block rounded-[10px] border border-border/80 bg-background p-4 transition-colors hover:bg-background/95";

export function KnowledgeCard({
  title,
  excerpt,
  fileCount,
  updatedLabel,
  to,
  className,
}: KnowledgeCardProps) {
  return (
    <Link aria-label={title} className={cn(baseCardClassName, className)} to={to}>
      <div className="flex h-full flex-col justify-between gap-6">
        <div className="space-y-3">
          <div className="flex items-start justify-between gap-3">
            <h2 className="text-lg font-bold leading-[27px] tracking-[-0.03em] text-foreground">
              {title}
            </h2>
            <span className="inline-flex size-8 shrink-0 items-center justify-center text-muted-foreground">
              <MoreVertical className="size-4" />
            </span>
          </div>
          <p className="line-clamp-3 text-xs leading-4 text-foreground/80">{excerpt}</p>
        </div>

        <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-xs leading-4 text-muted-foreground">
          <span className="inline-flex items-center gap-1">
            <File className="size-3.5" />
            {countLabel(fileCount, "file")} available
          </span>
          <span>{updatedLabel}</span>
        </div>
      </div>
    </Link>
  );
}

type KnowledgeCreateCardProps = {
  className?: string;
};

export function KnowledgeCreateCard({ className }: KnowledgeCreateCardProps) {
  return (
    <div
      className={cn(
        "flex min-h-[156px] flex-col items-center justify-center gap-3 rounded-[10px] bg-background p-4 text-center",
        "border border-border/80",
        className,
      )}
    >
      <span className="inline-flex size-12 items-center justify-center rounded-full bg-muted text-muted-foreground">
        <span aria-hidden="true" className="text-xl font-bold leading-5">
          +
        </span>
      </span>
      <span className="text-lg font-bold leading-[27px] tracking-[-0.03em] text-foreground">
        New library
      </span>
    </div>
  );
}
