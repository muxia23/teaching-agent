import { cn } from "@/lib/utils";

export type StepIndicatorItem = {
  label: string;
  index: number;
  active?: boolean;
};

type StepIndicatorProps = {
  items: StepIndicatorItem[];
  className?: string;
};

export function StepIndicator({ items, className }: StepIndicatorProps) {
  return (
    <div className={cn("flex flex-wrap items-center justify-center gap-x-12 gap-y-3", className)}>
      {items.map((item) => (
        <StepIndicatorStep key={`${item.index}-${item.label}`} {...item} />
      ))}
    </div>
  );
}

export function StepIndicatorStep({ label, index, active = false }: StepIndicatorItem) {
  return (
    <div className="inline-flex items-center gap-1">
      <span
        className={cn(
          "inline-flex min-h-5 items-center justify-center rounded-full px-2.5 py-1 text-[10px] font-bold leading-3 tracking-[0.08em]",
          active
            ? "bg-blue-700 text-blue-50"
            : "border border-[#d4d4d4] bg-background text-[#a3a3a3]",
        )}
      >
        {active ? `STEP ${index + 1}` : index + 1}
      </span>
      <span
        className={cn("text-xs font-bold leading-4", active ? "text-blue-700" : "text-[#a3a3a3]")}
      >
        {label}
      </span>
    </div>
  );
}
