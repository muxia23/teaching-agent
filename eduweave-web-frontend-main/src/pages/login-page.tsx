import { useMutation } from "@tanstack/react-query";
import { LogIn } from "lucide-react";
import { m } from "motion/react";
import { useForm, type Resolver } from "react-hook-form";
import { Navigate, useLocation, useNavigate } from "react-router-dom";
import { z } from "zod";

import { FeedbackBlock } from "@/components/app/feedback-block";
import { ewStaggerContainerVariants, ewStaggerItemVariants } from "@/components/app/motion-presets";
import { PageScaffold } from "@/components/app/page-scaffold";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { useAuth } from "@/features/auth/auth-context";
import { isDemoMode } from "@/lib/env";
import { getErrorMessage } from "@/services/api/api-error";
import { createSession } from "@/services/api/auth-service";

const loginSchema = z.object({
  username: z.string().min(1, "Enter your account"),
  password: z.string().min(1, "Enter your password"),
});

type LoginFormValues = z.infer<typeof loginSchema>;

const loginResolver: Resolver<LoginFormValues> = async (values) => {
  const result = loginSchema.safeParse(values);

  if (result.success) {
    return {
      values: result.data,
      errors: {},
    };
  }

  const errors = result.error.issues.reduce<Record<string, { message: string; type: string }>>(
    (allErrors, issue) => {
      const path = issue.path[0];

      if (typeof path === "string") {
        allErrors[path] = {
          type: issue.code,
          message: issue.message,
        };
      }

      return allErrors;
    },
    {},
  );

  return {
    values: {},
    errors,
  };
};

export function LoginPage() {
  const auth = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const form = useForm<LoginFormValues>({
    resolver: loginResolver,
    defaultValues: {
      username: "",
      password: "",
    },
  });
  const loginMutation = useMutation({
    mutationFn: createSession,
    onSuccess: (session) => {
      auth.login(session);
      const nextPath =
        (location.state as { from?: { pathname?: string } } | null)?.from?.pathname ?? "/projects";
      void navigate(nextPath, { replace: true });
    },
  });

  if (auth.isAuthenticated) {
    return <Navigate replace to="/projects" />;
  }

  return (
    <div className="ew-app-backdrop min-h-screen px-3 py-3">
      <PageScaffold
        align="center"
        density="relaxed"
        sectionClassName="ew-shell-frame rounded-[10px]"
        viewport="auth"
        width="full"
      >
        <m.div
          animate="show"
          className="grid gap-8 lg:grid-cols-[minmax(0,1fr)_420px]"
          initial="hidden"
          variants={ewStaggerContainerVariants}
        >
          <m.section
            className="flex flex-col justify-center space-y-4 lg:max-w-[420px]"
            variants={ewStaggerItemVariants}
          >
            <div className="space-y-4">
              <p className="text-base font-medium tracking-tight text-foreground">Teaching Agent</p>
              <div className="space-y-3">
                <p className="text-[30px] font-bold leading-none tracking-[-0.04em] text-foreground">
                  Lesson preparation
                </p>
                <h1 className="text-4xl font-bold leading-none tracking-[-0.05em] text-foreground sm:text-[48px]">
                  Sign in to prepare the next lesson.
                </h1>
              </div>
              <p className="max-w-xl text-sm leading-6 text-muted-foreground">
                A Multimodal AI Teaching Agent for Intelligent Teaching Preparation.
                {isDemoMode
                  ? " Demo mode is on. Use the sample teacher account below."
                  : " After sign-in, upload course materials, generate slides, then review the result."}
              </p>
            </div>
          </m.section>

          <m.section
            className="flex items-center justify-center lg:justify-end"
            variants={ewStaggerItemVariants}
          >
            <m.div
              className="w-full max-w-[420px] rounded-[10px] border border-border/80 bg-background p-6 sm:p-7"
              layout
            >
              <div className="space-y-2">
                <h2 className="text-[28px] font-bold leading-8 tracking-[-0.04em] text-foreground">
                  Continue with your account
                </h2>
                <p className="text-sm leading-5 text-muted-foreground">
                  Use your teacher account to open the current lesson.
                </p>
              </div>

              {isDemoMode ? (
                <div className="mt-5 rounded-[10px] bg-muted/70 px-4 py-3 text-sm leading-5 text-muted-foreground">
                  Demo account: teacher01 / 123456
                </div>
              ) : null}

              {loginMutation.isError ? (
                <div className="mt-5">
                  <FeedbackBlock
                    description={getErrorMessage(loginMutation.error)}
                    title="Sign-in failed"
                    tone="error"
                  />
                </div>
              ) : null}

              <form
                className="mt-6 space-y-4"
                onSubmit={form.handleSubmit((values) => loginMutation.mutate(values))}
              >
                <label className="block space-y-2">
                  <span className="text-sm font-medium">Account</span>
                  <Input placeholder="teacher01" {...form.register("username")} />
                  {form.formState.errors.username ? (
                    <p className="text-sm text-destructive">
                      {form.formState.errors.username.message}
                    </p>
                  ) : null}
                </label>

                <label className="block space-y-2">
                  <span className="text-sm font-medium">Password</span>
                  <Input placeholder="123456" type="password" {...form.register("password")} />
                  {form.formState.errors.password ? (
                    <p className="text-sm text-destructive">
                      {form.formState.errors.password.message}
                    </p>
                  ) : null}
                </label>

                <Button className="w-full" type="submit" variant="brand">
                  <LogIn className="size-4" />
                  {loginMutation.isPending ? "Signing in..." : "Sign in"}
                </Button>
              </form>
            </m.div>
          </m.section>
        </m.div>
      </PageScaffold>
    </div>
  );
}
