import { createContext, type PropsWithChildren, type ReactNode, useContext, useId } from "react";
import { LayoutGroup, m } from "motion/react";
import { Slot } from "radix-ui";
import { NavLink } from "react-router-dom";

import { ewMotionSpring } from "@/components/app/motion-presets";
import { cn } from "@/lib/utils";

const SegmentedTabsContext = createContext<string | null>(null);

export function SegmentedTabs({
  children,
  className,
  asChild = false,
}: PropsWithChildren<{ className?: string; asChild?: boolean }>) {
  const Comp = asChild ? Slot.Root : "div";
  const layoutId = useId();

  return (
    <LayoutGroup id={layoutId}>
      <SegmentedTabsContext.Provider value={`${layoutId}-indicator`}>
        <Comp
          className={cn("inline-flex items-center rounded-[10px] bg-muted p-[3px]", className)}
          data-slot="segmented-tabs"
        >
          {children}
        </Comp>
      </SegmentedTabsContext.Provider>
    </LayoutGroup>
  );
}

const baseItemClassName =
  "relative inline-flex min-h-[29px] items-center justify-center overflow-hidden rounded-[10px] px-3 py-1 text-sm font-medium text-foreground/80 transition-[color,transform] duration-200 hover:text-foreground";

function SegmentedItemContent({ active, label }: { active: boolean; label: ReactNode }) {
  const layoutId = useContext(SegmentedTabsContext);

  return (
    <>
      {active && layoutId ? (
        <m.span
          className="absolute inset-0 rounded-[8px] bg-background shadow-[0_1px_2px_-1px_rgba(0,0,0,0.1),0_1px_3px_rgba(0,0,0,0.1)]"
          layoutId={layoutId}
          transition={ewMotionSpring}
        />
      ) : null}
      <span className="relative z-[1]">{label}</span>
    </>
  );
}

export function SegmentedTabLink({
  to,
  label,
  end,
}: {
  to: string;
  label: ReactNode;
  end?: boolean;
}) {
  return (
    <NavLink
      className={({ isActive }) =>
        cn(baseItemClassName, isActive ? "text-foreground" : "hover:bg-background/70")
      }
      end={end}
      to={to}
    >
      {({ isActive }) => <SegmentedItemContent active={isActive} label={label} />}
    </NavLink>
  );
}

export function SegmentedTabButton({
  label,
  active = false,
  onClick,
}: {
  label: ReactNode;
  active?: boolean;
  onClick?: () => void;
}) {
  return (
    <button
      className={cn(baseItemClassName, active ? "text-foreground" : "hover:bg-background/70")}
      onClick={onClick}
      type="button"
    >
      <SegmentedItemContent active={active} label={label} />
    </button>
  );
}
