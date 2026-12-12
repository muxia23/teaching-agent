import type { PropsWithChildren, ReactNode } from "react";

import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { cn } from "@/lib/utils";

type SurfaceCardProps = PropsWithChildren<{
  title?: string;
  description?: string;
  action?: ReactNode;
  className?: string;
}>;

export function SurfaceCard({ title, description, action, className, children }: SurfaceCardProps) {
  return (
    <Card className={cn("transition-[border-color,background-color] duration-200", className)}>
      {title || description || action ? (
        <CardHeader className="p-4 pb-4 md:p-5 md:pb-4">
          <div className="space-y-1">
            {title ? <CardTitle>{title}</CardTitle> : null}
            {description ? <CardDescription>{description}</CardDescription> : null}
          </div>
          {action ? <div className="w-full shrink-0 sm:w-auto">{action}</div> : null}
        </CardHeader>
      ) : null}
      <CardContent className={cn(title || description || action ? "pt-0" : "p-4 md:p-5")}>
        {children}
      </CardContent>
    </Card>
  );
}
