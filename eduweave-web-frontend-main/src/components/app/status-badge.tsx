import { Badge } from "@/components/ui/badge";

type StatusTone = "neutral" | "success" | "warning" | "danger" | "info";

export function StatusBadge({ label, tone = "neutral" }: { label: string; tone?: StatusTone }) {
  return <Badge variant={tone}>{label}</Badge>;
}
