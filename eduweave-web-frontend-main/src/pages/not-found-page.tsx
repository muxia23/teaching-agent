import { NavLink } from "react-router-dom";

import { AppShell } from "@/components/app/app-shell";
import { PageScaffold } from "@/components/app/page-scaffold";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader } from "@/components/ui/card";
import { useAuth } from "@/features/auth/auth-context";

export function NotFoundPage() {
  const { user } = useAuth();
  const body = (
    <PageScaffold align="center" viewport="screen">
      <Card className="mx-auto w-full max-w-xl bg-muted/40 text-center">
        <CardHeader className="flex-col items-center text-center sm:flex-col sm:items-center sm:justify-center">
          <p className="text-sm font-medium uppercase tracking-[0.3em] text-muted-foreground">404</p>
          <h1 className="text-4xl font-medium tracking-[-0.04em] text-foreground">Page not found</h1>
        </CardHeader>
        <CardContent className="pt-0">
          <Button asChild size="sm" variant="outline">
            <NavLink to="/projects">Back to lessons</NavLink>
          </Button>
        </CardContent>
      </Card>
    </PageScaffold>
  );

  if (!user) {
    return <div className="bg-background px-3 py-3">{body}</div>;
  }

  return <AppShell>{body}</AppShell>;
}
