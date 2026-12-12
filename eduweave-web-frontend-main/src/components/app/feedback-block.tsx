import type { ReactNode } from "react";
import { m } from "motion/react";

import { ewPanelVariants } from "@/components/app/motion-presets";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";

export function FeedbackBlock({
  title,
  description,
  tone = "info",
  action,
}: {
  title: string;
  description: string;
  tone?: "info" | "error" | "success";
  action?: ReactNode;
}) {
  return (
    <m.div animate="show" exit="exit" initial="hidden" variants={ewPanelVariants}>
      <Alert variant={tone}>
        <div className="space-y-1.5">
          <AlertTitle>{title}</AlertTitle>
          <AlertDescription>{description}</AlertDescription>
          {action ? <div className="pt-1">{action}</div> : null}
        </div>
      </Alert>
    </m.div>
  );
}
