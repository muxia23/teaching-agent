import type { ReactNode } from "react";

import { cn } from "@/lib/utils";

type PageHeaderProps = {
  title: string;
  description?: string;
  action?: ReactNode;
  eyebrow?: string;
  size?: "default" | "hero";
  className?: string;
};

export function PageHeader({
  title,
  description,
  action,
  eyebrow,
  size = "default",
  className,
}: PageHeaderProps) {
  return (
    <div
      className={cn("flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between", className)}
    >
      <div className="min-w-0 space-y-1.5">
        {eyebrow ? <p className="ew-kicker">{eyebrow}</p> : null}
        <h1
          className={cn(
            "text-foreground",
            size === "hero"
              ? "text-4xl font-bold leading-none tracking-[-0.04em] sm:text-6xl"
              : "text-2xl font-medium leading-7 tracking-[-0.03em]",
          )}
        >
          {title}
        </h1>
        {description ? (
          <p className="max-w-3xl text-sm leading-5 text-muted-foreground">{description}</p>
        ) : null}
      </div>
      {action ? <div className="w-full shrink-0 sm:w-auto">{action}</div> : null}
    </div>
  );
}
