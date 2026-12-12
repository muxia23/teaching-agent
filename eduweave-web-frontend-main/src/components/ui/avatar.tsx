import { cn } from "@/lib/utils";

type AvatarProps = {
  label: string;
  size?: "regular" | "large";
  className?: string;
};

export function Avatar({ label, size = "regular", className }: AvatarProps) {
  return (
    <span
      className={cn(
        "inline-flex items-center justify-center rounded-full bg-muted font-bold text-foreground",
        size === "regular" ? "size-9 text-sm leading-5" : "size-[72px] text-[21px] leading-[30px]",
        className,
      )}
    >
      {label}
    </span>
  );
}
