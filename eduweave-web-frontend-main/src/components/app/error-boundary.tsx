import type { ErrorInfo, PropsWithChildren, ReactNode } from "react";
import { Component } from "react";
import { m } from "motion/react";

import { ewPanelVariants } from "@/components/app/motion-presets";
import { PageScaffold } from "@/components/app/page-scaffold";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";

type AppErrorBoundaryProps = PropsWithChildren<{
  fallback?: ReactNode;
}>;

type AppErrorBoundaryState = {
  error: Error | null;
};

export class AppErrorBoundary extends Component<AppErrorBoundaryProps, AppErrorBoundaryState> {
  public override state: AppErrorBoundaryState = {
    error: null,
  };

  public static getDerivedStateFromError(error: Error): AppErrorBoundaryState {
    return { error };
  }

  public override componentDidCatch(error: Error, errorInfo: ErrorInfo) {
    console.error("Unhandled application error", error, errorInfo);
  }

  private readonly handleReset = () => {
    this.setState({ error: null });
  };

  public override render() {
    if (this.state.error) {
      return (
        this.props.fallback ?? (
          <div className="bg-background px-3 py-3">
            <PageScaffold align="center" viewport="screen">
              <m.div
                animate="show"
                className="mx-auto w-full max-w-xl"
                initial="hidden"
                variants={ewPanelVariants}
              >
                <Card className="bg-background">
                  <CardHeader className="space-y-3">
                    <p className="text-sm font-medium uppercase tracking-[0.25em] text-muted-foreground">
                      Application Error
                    </p>
                    <CardTitle className="text-2xl font-medium tracking-tight">
                      Something went wrong
                    </CardTitle>
                    <p className="text-sm leading-6 text-muted-foreground">
                      Try the action again. If it keeps failing, check the lesson you were editing.
                    </p>
                  </CardHeader>
                  <CardContent className="flex flex-wrap gap-3">
                    <Button onClick={this.handleReset} type="button" variant="brand">
                      Try again
                    </Button>
                    <Button
                      onClick={() => window.location.assign("/projects")}
                      type="button"
                      variant="outline"
                    >
                      Back to lessons
                    </Button>
                  </CardContent>
                </Card>
              </m.div>
            </PageScaffold>
          </div>
        )
      );
    }

    return this.props.children;
  }
}
