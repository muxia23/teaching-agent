import { m } from "motion/react";

import { ewPanelVariants } from "@/components/app/motion-presets";
import { Card, CardContent } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";

export function LoadingBlock({ label = "Loading..." }: { label?: string }) {
  return (
    <m.div animate="show" exit="exit" initial="hidden" variants={ewPanelVariants}>
      <Card>
        <CardContent className="flex flex-col items-center gap-4 px-4 py-10 text-center">
          <Skeleton className="h-4 w-24 rounded-full" />
          <p className="text-sm text-muted-foreground">{label}</p>
        </CardContent>
      </Card>
    </m.div>
  );
}
