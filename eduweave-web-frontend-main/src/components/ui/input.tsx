import * as React from "react";

import { cn } from "@/lib/utils";

const Input = React.forwardRef<HTMLInputElement, React.ComponentProps<"input">>(
  ({ className, type = "text", ...props }, ref) => (
    <input
      ref={ref}
      className={cn("ew-input", className)}
      data-slot="input"
      type={type}
      {...props}
    />
  ),
);

Input.displayName = "Input";

export { Input };
