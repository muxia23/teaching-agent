import type { ReactNode } from "react";
import { m } from "motion/react";

import { ewPanelVariants } from "@/components/app/motion-presets";
import { Card, CardContent } from "@/components/ui/card";

type EmptyStateProps = {
  title: string;
  description: string;
  action?: ReactNode;
};

export function EmptyState({ title, description, action }: EmptyStateProps) {
  return (
    <m.div animate="show" exit="exit" initial="hidden" variants={ewPanelVariants}>
      <Card className="border-dashed bg-muted/50">
        <CardContent className="px-5 py-10 text-center">
          <div className="mx-auto max-w-md space-y-3">
            <h3 className="text-lg font-semibold tracking-tight">{title}</h3>
            <p className="text-sm leading-6 text-muted-foreground">{description}</p>
            {action ? <div className="pt-1">{action}</div> : null}
          </div>
        </CardContent>
      </Card>
    </m.div>
  );
}
