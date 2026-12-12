import type { PropsWithChildren, ReactNode } from "react";
import { m } from "motion/react";

import { ewMotionTransition } from "@/components/app/motion-presets";
import { cn } from "@/lib/utils";

type PageScaffoldProps = PropsWithChildren<{
  width?: "regular" | "wide" | "full";
  align?: "start" | "center";
  viewport?: "shell" | "auth" | "screen";
  density?: "compact" | "default" | "relaxed";
  className?: string;
  sectionClassName?: string;
}>;

const widthClassNames = {
  regular: "max-w-[1152px]",
  wide: "max-w-[1248px]",
  full: "max-w-[1440px]",
} as const;

const alignClassNames = {
  start: "ew-page-shell--start",
  center: "ew-page-shell--center",
} as const;

const viewportClassNames = {
  shell: "ew-page-shell--shell",
  auth: "ew-page-shell--auth",
  screen: "ew-page-shell--screen",
} as const;

const densityClassNames = {
  compact: "ew-page-section--compact",
  default: "",
  relaxed: "ew-page-section--relaxed",
} as const;

export function PageScaffold({
  children,
  width = "regular",
  align = "start",
  viewport = "shell",
  density = "default",
  className,
  sectionClassName,
}: PageScaffoldProps) {
  return (
    <div
      className={cn(
        "ew-page-shell",
        widthClassNames[width],
        alignClassNames[align],
        viewportClassNames[viewport],
        className,
      )}
    >
      <m.section
        animate={{ opacity: 1, y: 0 }}
        className={cn("ew-page-section ew-reveal", densityClassNames[density], sectionClassName)}
        initial={{ opacity: 0, y: 10 }}
        transition={ewMotionTransition}
      >
        {children}
      </m.section>
    </div>
  );
}

export function PageSplitLayout({
  leading,
  trailing,
  className,
  leadingClassName,
  trailingClassName,
}: {
  leading: ReactNode;
  trailing: ReactNode;
  className?: string;
  leadingClassName?: string;
  trailingClassName?: string;
}) {
  return (
    <m.div
      className={cn("ew-page-split grid gap-6 lg:gap-8", className)}
      layout
      transition={ewMotionTransition}
    >
      <m.div className={cn("min-w-0", leadingClassName)} layout transition={ewMotionTransition}>
        {leading}
      </m.div>
      <m.div className={cn("min-w-0", trailingClassName)} layout transition={ewMotionTransition}>
        {trailing}
      </m.div>
    </m.div>
  );
}
