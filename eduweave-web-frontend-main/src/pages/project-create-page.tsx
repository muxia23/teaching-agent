import { m } from "motion/react";
import { useState } from "react";
import { useForm, type Resolver } from "react-hook-form";
import { Link, useNavigate } from "react-router-dom";
import { z } from "zod";

import { FeedbackBlock } from "@/components/app/feedback-block";
import { ewStaggerContainerVariants, ewStaggerItemVariants } from "@/components/app/motion-presets";
import { PageHeader } from "@/components/app/page-header";
import { PageScaffold } from "@/components/app/page-scaffold";
import { SurfaceCard } from "@/components/app/surface-card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { StepIndicator } from "@/components/ui/step-indicator";
import { Textarea } from "@/components/ui/textarea";
import { useCreateProjectMutation } from "@/features/projects/queries";
import { getErrorMessage } from "@/services/api/api-error";

const defaultProjectTemplate = {
  subject: "Data structures",
  chapterTitle: "Binary search trees",
  gradeLevel: "Year 2",
  duration: "90 minutes",
  description:
    "For a university data structures course, explain binary search tree search, insertion, and deletion, and generate slides with worked examples.",
};

const projectFields = [
  { label: "Subject", placeholder: `For example: ${defaultProjectTemplate.subject}` },
  { label: "Topic", placeholder: `For example: ${defaultProjectTemplate.chapterTitle}` },
  { label: "Level / year", placeholder: `For example: ${defaultProjectTemplate.gradeLevel}` },
  { label: "Duration", placeholder: `For example: ${defaultProjectTemplate.duration}` },
];

const projectSteps = [
  { step: "STEP 1", label: "Set the teaching task", active: true },
  { step: "2", label: "Link materials", active: false },
  { step: "3", label: "Generate and revise", active: false },
];

const projectCreateSchema = z.object({
  subject: z.string().min(1, "Enter a subject"),
  chapterTitle: z.string().min(1, "Enter a topic"),
  gradeLevel: z.string().optional(),
  duration: z.string().optional(),
  description: z.string().min(10, "Add a fuller description of the teaching goals"),
});

type ProjectCreateFormValues = z.infer<typeof projectCreateSchema>;

const projectCreateResolver: Resolver<ProjectCreateFormValues> = async (values) => {
  const result = projectCreateSchema.safeParse(values);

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

export function ProjectCreatePage() {
  const navigate = useNavigate();
  const [subjectValue, setSubjectValue] = useState(defaultProjectTemplate.subject);
  const createProjectMutation = useCreateProjectMutation();
  const form = useForm<ProjectCreateFormValues>({
    resolver: projectCreateResolver,
    defaultValues: {
      subject: defaultProjectTemplate.subject,
      chapterTitle: defaultProjectTemplate.chapterTitle,
      gradeLevel: defaultProjectTemplate.gradeLevel,
      duration: defaultProjectTemplate.duration,
      description: defaultProjectTemplate.description,
    },
  });

  return (
    <PageScaffold width="wide">
      <div className="ew-page-stack">
        <PageHeader title="New lesson" />

        <m.div
          animate="show"
          className="grid gap-4 xl:grid-cols-[minmax(0,1fr)_320px]"
          initial="hidden"
          variants={ewStaggerContainerVariants}
        >
          <m.div variants={ewStaggerItemVariants}>
            <SurfaceCard title="Basics">
              {createProjectMutation.isError ? (
                <div className="mb-5">
                  <FeedbackBlock
                    description={getErrorMessage(createProjectMutation.error)}
                    title="Could not create the lesson"
                    tone="error"
                  />
                </div>
              ) : null}

              <form
                className="space-y-5"
                onSubmit={(event) => {
                  event.preventDefault();
                  const data = new FormData(event.currentTarget);
                  const parsed = projectCreateSchema.safeParse({
                    subject: String(data.get("subject") ?? ""),
                    chapterTitle: String(data.get("chapterTitle") ?? ""),
                    gradeLevel: String(data.get("gradeLevel") ?? ""),
                    duration: String(data.get("duration") ?? ""),
                    description: String(data.get("description") ?? ""),
                  });

                  if (!parsed.success) {
                    form.clearErrors();
                    for (const issue of parsed.error.issues) {
                      const path = issue.path[0];

                      if (typeof path === "string") {
                        form.setError(path as keyof ProjectCreateFormValues, {
                          message: issue.message,
                        });
                      }
                    }
                    return;
                  }

                  const values = parsed.data;
                  void createProjectMutation
                    .mutateAsync({
                      name: values.chapterTitle,
                      subject: values.subject,
                      gradeLevel: values.gradeLevel,
                      chapterTitle: values.chapterTitle,
                      description: `${values.description}${values.duration ? `\nDuration: ${values.duration}` : ""}`,
                    })
                    .then((project) => {
                      void navigate(`/projects/${project.id}`);
                    });
                }}
              >
                <div className="grid gap-4 sm:grid-cols-2">
                  {projectFields.map((field, index) => {
                    const fieldName = ["subject", "chapterTitle", "gradeLevel", "duration"][
                      index
                    ] as keyof ProjectCreateFormValues;

                    return (
                      <label key={field.label} className="space-y-2">
                        <span className="text-sm font-medium">{field.label}</span>
                        <Input
                          placeholder={field.placeholder}
                          {...form.register(fieldName, {
                            onChange: (event) => {
                              if (fieldName === "subject") {
                                setSubjectValue(event.target.value);
                              }
                            },
                          })}
                        />
                        {form.formState.errors[fieldName] ? (
                          <p className="text-sm text-destructive">
                            {form.formState.errors[fieldName]?.message}
                          </p>
                        ) : null}
                      </label>
                    );
                  })}
                </div>

                <label className="block space-y-2">
                  <span className="text-sm font-medium">Teaching goals and expected outputs</span>
                  <Textarea
                    className="min-h-40"
                    placeholder={`${defaultProjectTemplate.description} You can also add goals, key points, and how the class should run.`}
                    {...form.register("description")}
                  />
                  {form.formState.errors.description ? (
                    <p className="text-sm text-destructive">
                      {form.formState.errors.description.message}
                    </p>
                  ) : null}
                </label>

                <div className="flex flex-wrap gap-3">
                  <Button size="sm" type="submit" variant="brand">
                    {createProjectMutation.isPending ? "Creating..." : "Create and open workspace"}
                  </Button>
                  <Button asChild size="sm" variant="outline">
                    <Link to="/projects">Back to lessons</Link>
                  </Button>
                </div>
              </form>
            </SurfaceCard>
          </m.div>

          <m.div variants={ewStaggerItemVariants}>
            <SurfaceCard title="Lesson flow">
              <div className="space-y-4">
                <p className="text-sm leading-6 text-muted-foreground">
                  Subject:{" "}
                  <span className="font-medium text-foreground">{subjectValue || "Not set"}</span>
                </p>
                <StepIndicator
                  className="items-start justify-start gap-x-6"
                  items={projectSteps.map((item, index) => ({
                    label: item.label,
                    index,
                    active: item.active,
                  }))}
                />
                <div className="space-y-3 rounded-[10px] bg-muted/50 px-4 py-3 text-sm leading-6 text-muted-foreground">
                  {[
                    "Keep the subject, topic, duration, and goals.",
                    "After you create the lesson, upload materials and start generation from the workspace.",
                    "This works in both demo mode and real API mode.",
                  ].map((line) => (
                    <p key={line}>{line}</p>
                  ))}
                </div>
              </div>
            </SurfaceCard>
          </m.div>
        </m.div>
      </div>
    </PageScaffold>
  );
}
