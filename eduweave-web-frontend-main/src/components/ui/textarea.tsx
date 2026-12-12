import * as React from "react";

import { cn } from "@/lib/utils";

const Textarea = React.forwardRef<HTMLTextAreaElement, React.ComponentProps<"textarea">>(
  ({ className, ...props }, ref) => (
    <textarea ref={ref} className={cn("ew-textarea", className)} data-slot="textarea" {...props} />
  ),
);

Textarea.displayName = "Textarea";

export { Textarea };
