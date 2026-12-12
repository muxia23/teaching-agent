import { m } from "motion/react";
import { useEffect } from "react";
import { Link, useParams } from "react-router-dom";
import { useForm, type Resolver } from "react-hook-form";
import { z } from "zod";

import { FeedbackBlock } from "@/components/app/feedback-block";
import { LoadingBlock } from "@/components/app/loading-block";
import { ewStaggerContainerVariants, ewStaggerItemVariants } from "@/components/app/motion-presets";
import { PageHeader } from "@/components/app/page-header";
import { PageScaffold } from "@/components/app/page-scaffold";
import { SurfaceCard } from "@/components/app/surface-card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Select } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { useProjectQuery, useUpdateProjectMutation } from "@/features/projects/queries";
import { countLabel } from "@/lib/format";
import { getErrorMessage } from "@/services/api/api-error";
import type { ProjectStatus } from "@/services/api/types";

const projectSettingsSchema = z.object({
  name: z.string().min(1, "Enter a lesson name"),
  subject: z.string().min(1, "Enter a subject"),
  gradeLevel: z.string().optional(),
  chapterTitle: z.string().optional(),
  semester: z.string().optional(),
  description: z.string().optional(),
  status: z.enum(["DRAFT", "ACTIVE", "ARCHIVED"]),
  tags: z.string().optional(),
});

type ProjectSettingsFormValues = z.infer<typeof projectSettingsSchema>;

const projectSettingsResolver: Resolver<ProjectSettingsFormValues> = async (values) => {
  const result = projectSettingsSchema.safeParse(values);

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

function getProjectStatusLabel(status: ProjectStatus) {
  if (status === "ACTIVE") {
    return "Active";
  }

  if (status === "ARCHIVED") {
    return "Archived";
  }

  return "Draft";
}

export function ProjectSettingsPage() {
  const { projectId } = useParams();
  const projectQuery = useProjectQuery(projectId);
  const updateProjectMutation = useUpdateProjectMutation(projectId);
  const form = useForm<ProjectSettingsFormValues>({
    resolver: projectSettingsResolver,
    defaultValues: {
      name: "",
      subject: "",
      gradeLevel: "",
      chapterTitle: "",
      semester: "",
      description: "",
      status: "DRAFT",
      tags: "",
    },
  });

  useEffect(() => {
    if (!projectQuery.data) {
      return;
    }

    form.reset({
      name: projectQuery.data.name,
      subject: projectQuery.data.subject,
      gradeLevel: projectQuery.data.gradeLevel ?? "",
      chapterTitle: projectQuery.data.chapterTitle ?? "",
      semester: projectQuery.data.semester ?? "",
      description: projectQuery.data.description ?? "",
      status: projectQuery.data.status,
      tags: projectQuery.data.tags?.join(", ") ?? "",
    });
  }, [form, projectQuery.data]);

  if (projectQuery.isLoading) {
    return <LoadingBlock label="Loading lesson settings..." />;
  }

  if (projectQuery.isError || !projectQuery.data) {
    return (
      <FeedbackBlock
        description={getErrorMessage(projectQuery.error, "Could not load lesson settings")}
        title="Could not load settings"
        tone="error"
      />
    );
  }

  const project = projectQuery.data;
  const overviewRows = [
    ["Subject", project.subject],
    ["Year", project.gradeLevel ?? "Not set"],
    ["Chapter", project.chapterTitle ?? "Not set"],
    ["Status", getProjectStatusLabel(project.status)],
    [
      "Updated",
      new Date(project.updatedAt).toLocaleString("en-GB", {
        day: "numeric",
        month: "short",
        year: "numeric",
        hour: "2-digit",
        minute: "2-digit",
      }),
    ],
  ];

  return (
    <PageScaffold width="wide">
      <div className="ew-page-stack">
        <PageHeader
          action={
            <Button asChild size="sm" variant="outline">
              <Link to={`/projects/${project.id}`}>Back to workspace</Link>
            </Button>
          }
          title="Lesson settings"
        />

        <m.div
          animate="show"
          className="grid gap-5 xl:grid-cols-[280px_minmax(0,1fr)]"
          initial="hidden"
          variants={ewStaggerContainerVariants}
        >
          <m.div variants={ewStaggerItemVariants}>
            <SurfaceCard title="Overview">
              <div className="ew-soft-strip mb-4">
                {`${countLabel(project.metrics.materialCount, "material")} · ${countLabel(project.metrics.artifactCount, "output")}`}
              </div>
              <m.div className="space-y-3 text-sm" layout>
                {overviewRows.map(([label, value]) => (
                  <m.div
                    key={label}
                    className="ew-list-panel flex items-center justify-between gap-4 px-3 py-2.5"
                    layout
                  >
                    <span className="text-muted-foreground">{label}</span>
                    <span className="text-right text-foreground">{value}</span>
                  </m.div>
                ))}
              </m.div>
            </SurfaceCard>
          </m.div>

          <m.div variants={ewStaggerItemVariants}>
            <SurfaceCard title="Basics">
              {updateProjectMutation.isError ? (
                <div className="mb-5">
                  <FeedbackBlock
                    description={getErrorMessage(updateProjectMutation.error, "Could not save the lesson")}
                    title="Could not save"
                    tone="error"
                  />
                </div>
              ) : null}

              {updateProjectMutation.isSuccess ? (
                <div className="ew-note-panel mb-5">Saved. Lesson settings are updated.</div>
              ) : null}

              <form
                className="space-y-5"
                onSubmit={form.handleSubmit(async (values) => {
                  await updateProjectMutation.mutateAsync({
                    name: values.name,
                    subject: values.subject,
                    gradeLevel: values.gradeLevel || undefined,
                    chapterTitle: values.chapterTitle || undefined,
                    semester: values.semester || undefined,
                    description: values.description || undefined,
                    status: values.status,
                    tags: values.tags
                      ?.split(",")
                      .map((tag) => tag.trim())
                      .filter(Boolean),
                  });
                })}
              >
                <div className="grid gap-4 sm:grid-cols-2">
                  {[
                    ["name", "Lesson name", "For example: Binary search trees"],
                    ["subject", "Subject", "For example: Data structures"],
                    ["gradeLevel", "Year", "For example: Year 2"],
                    ["chapterTitle", "Chapter", "For example: Binary search trees"],
                    ["semester", "Term", "For example: Autumn"],
                    ["tags", "Tags", "Separate tags with commas"],
                  ].map(([fieldName, label, placeholder]) => {
                    const typedFieldName = fieldName as keyof ProjectSettingsFormValues;

                    return (
                      <label key={fieldName} className="space-y-2">
                        <span className="text-sm font-medium">{label}</span>
                        <Input placeholder={placeholder} {...form.register(typedFieldName)} />
                        {form.formState.errors[typedFieldName] ? (
                          <p className="text-sm text-destructive">
                            {form.formState.errors[typedFieldName]?.message}
                          </p>
                        ) : null}
                      </label>
                    );
                  })}

                  <label className="space-y-2">
                    <span className="text-sm font-medium">Status</span>
                    <Select {...form.register("status")}>
                      {(["DRAFT", "ACTIVE", "ARCHIVED"] as const).map((status) => (
                        <option key={status} value={status}>
                          {getProjectStatusLabel(status)}
                        </option>
                      ))}
                    </Select>
                  </label>
                </div>

                <label className="block space-y-2">
                  <span className="text-sm font-medium">Description</span>
                  <Textarea
                    className="min-h-40"
                    placeholder="Describe the lesson goal, slide style, and how the class should run."
                    {...form.register("description")}
                  />
                </label>

                <div className="flex flex-wrap gap-3">
                  <Button
                    disabled={updateProjectMutation.isPending}
                    size="sm"
                    type="submit"
                    variant="brand"
                  >
                    {updateProjectMutation.isPending ? "Saving..." : "Save settings"}
                  </Button>
                  <Button
                    disabled={updateProjectMutation.isPending}
                    onClick={() => {
                      form.reset({
                        name: project.name,
                        subject: project.subject,
                        gradeLevel: project.gradeLevel ?? "",
                        chapterTitle: project.chapterTitle ?? "",
                        semester: project.semester ?? "",
                        description: project.description ?? "",
                        status: project.status,
                        tags: project.tags?.join(", ") ?? "",
                      });
                    }}
                    size="sm"
                    type="button"
                    variant="outline"
                  >
                    Reset changes
                  </Button>
                </div>
              </form>
            </SurfaceCard>
          </m.div>
        </m.div>
      </div>
    </PageScaffold>
  );
}
