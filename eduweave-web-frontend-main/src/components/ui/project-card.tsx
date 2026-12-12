import type { ReactNode } from "react";
import { BookA, MoreVertical } from "lucide-react";
import { Link } from "react-router-dom";

import { cn } from "@/lib/utils";

type ProjectCardProps = {
  title: string;
  subtitle: string;
  to: string;
  ariaLabel?: string;
  variant?: "default" | "long";
  className?: string;
  action?: ReactNode;
};

const interactiveCardClassName =
  "ew-hover-lift block rounded-[10px] border border-border/80 bg-background transition-colors hover:bg-background/95";

export function ProjectCard({
  title,
  subtitle,
  to,
  ariaLabel,
  variant = "default",
  className,
  action,
}: ProjectCardProps) {
  if (variant === "long") {
    return (
      <div className={cn(interactiveCardClassName, "flex items-center gap-3 p-4", className)}>
        <Link aria-label={ariaLabel ?? title} className="block min-w-0 flex-1" to={to}>
          <div className="flex items-center justify-between gap-3">
            <div className="flex min-w-0 items-center gap-4">
              <span className="inline-flex shrink-0 items-center justify-center text-muted-foreground/65">
                <BookA aria-hidden="true" className="size-9 -rotate-[15deg]" strokeWidth={1.8} />
              </span>
              <div className="min-w-0 space-y-2">
                <p className="line-clamp-2 text-lg font-bold leading-[27px] tracking-[-0.03em] text-foreground">
                  {title}
                </p>
                <p className="text-xs leading-4 text-foreground/80">{subtitle}</p>
              </div>
            </div>
          </div>
        </Link>

        {action ?? (
          <span className="inline-flex size-8 shrink-0 items-center justify-center text-muted-foreground">
            <MoreVertical className="size-4" />
          </span>
        )}
      </div>
    );
  }

  return (
    <div className={cn(interactiveCardClassName, "p-4", className)}>
      <div className="flex items-start justify-between gap-3">
        <Link
          aria-label={ariaLabel ?? title}
          className="block min-w-0 flex-1 space-y-4"
          to={to}
        >
          <div className="flex items-start justify-between gap-3">
            <span className="inline-flex shrink-0 items-center justify-center text-muted-foreground/65">
              <BookA aria-hidden="true" className="size-9 -rotate-[15deg]" strokeWidth={1.8} />
            </span>
          </div>

          <div className="space-y-2">
            <p className="line-clamp-2 text-lg font-bold leading-[27px] tracking-[-0.03em] text-foreground">
              {title}
            </p>
            <p className="text-xs leading-4 text-foreground/80">{subtitle}</p>
          </div>
        </Link>

        {action ?? (
          <span className="inline-flex size-8 items-center justify-center text-muted-foreground">
            <MoreVertical className="size-4" />
          </span>
        )}
      </div>
    </div>
  );
}

type ProjectCreateCardProps = {
  to: string;
  className?: string;
};

export function ProjectCreateCard({ to, className }: ProjectCreateCardProps) {
  return (
    <Link
      aria-label="New lesson"
      className={cn(
        interactiveCardClassName,
        "flex min-h-[156px] flex-col items-center justify-center gap-3 p-4 text-center",
        className,
      )}
      to={to}
    >
      <span className="inline-flex size-12 items-center justify-center rounded-full bg-muted text-muted-foreground">
        <span aria-hidden="true" className="text-xl font-bold leading-5">
          +
        </span>
      </span>
      <span className="text-lg font-bold leading-[27px] tracking-[-0.03em] text-foreground">
        New lesson
      </span>
    </Link>
  );
}
