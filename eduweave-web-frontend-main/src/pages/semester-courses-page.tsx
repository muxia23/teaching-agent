import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";

import { FeedbackBlock } from "@/components/app/feedback-block";
import { LoadingBlock } from "@/components/app/loading-block";
import { PageScaffold } from "@/components/app/page-scaffold";
import { StatusBadge } from "@/components/app/status-badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";
import { CourseLibraryPanel } from "@/features/courses/course-library-panel";
import { getErrorMessage } from "@/services/api/api-error";
import { queryKeys } from "@/services/api/query-keys";
import {
  getSemesterCourse,
  importSemesterCourse,
  listSemesterCourses,
  openCourseWeek,
  semesterQueryKeys,
  startSemesterTask,
  type CourseStatus,
} from "@/services/api/semester-course-service";

const statusLabels: Record<CourseStatus, string> = {
  PARSING: "Reading semester goals",
  PARSE_FAILED: "Import needs attention",
  REVIEW: "Ready to review",
  DRAFTING: "Drafting weekly outlines",
  DRAFT_FAILED: "Drafting needs attention",
  READY: "Outlines ready",
};

function isWorking(status?: CourseStatus) {
  return status === "PARSING" || status === "DRAFTING";
}

export function SemesterCoursesPage() {
  const courses = useQuery({
    queryKey: semesterQueryKeys.list,
    queryFn: listSemesterCourses,
    refetchInterval: (query) =>
      query.state.data?.some((course) => isWorking(course.status)) ? 3000 : false,
  });

  return (
    <PageScaffold sectionClassName="space-y-5">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-semibold">Semester courses</h1>
        <Button asChild variant="brand">
          <Link to="/courses/new">New course</Link>
        </Button>
      </header>
      {courses.isPending ? <LoadingBlock label="Loading courses..." /> : null}
      {courses.isError ? (
        <FeedbackBlock
          title="Could not load courses"
          description={getErrorMessage(courses.error)}
          tone="error"
        />
      ) : null}
      {courses.data?.length === 0 ? (
        <p className="ew-soft-block text-sm text-muted-foreground">
          Import your semester goals to start a course.
        </p>
      ) : null}
      <ul className="grid gap-3 md:grid-cols-2">
        {courses.data?.map((course) => (
          <li key={course.id}>
            <Link
              className="ew-detail-panel flex items-start justify-between gap-3"
              to={`/courses/${course.id}`}
            >
              <span className="min-w-0">
                <span className="block break-words font-medium">{course.name}</span>
                <span className="text-sm text-muted-foreground">{course.semester}</span>
              </span>
              <StatusBadge
                label={statusLabels[course.status]}
                tone={course.status === "READY" ? "success" : "neutral"}
              />
            </Link>
          </li>
        ))}
      </ul>
    </PageScaffold>
  );
}

export function SemesterCourseCreatePage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [method, setMethod] = useState<"file" | "text">("file");
  const create = useMutation({
    mutationFn: importSemesterCourse,
    onSuccess: (course) => {
      queryClient.setQueryData(semesterQueryKeys.course(course.id), course);
      void queryClient.invalidateQueries({ queryKey: semesterQueryKeys.list });
      navigate(`/courses/${course.id}`);
    },
  });

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    create.mutate(new FormData(event.currentTarget));
  }

  return (
    <PageScaffold sectionClassName="space-y-4">
      <Link className="text-sm text-muted-foreground underline" to="/courses">
        Semester courses
      </Link>
      <h1 className="text-2xl font-semibold" id="new-course-heading">
        New semester course
      </h1>
      <form
        aria-labelledby="new-course-heading"
        className="ew-detail-panel max-w-2xl space-y-4"
        encType="multipart/form-data"
        method="post"
        onSubmit={submit}
      >
        <label className="block space-y-1.5">
          <span className="text-sm font-medium">Course name (required)</span>
          <Input name="name" maxLength={180} required />
        </label>
        <label className="block space-y-1.5">
          <span className="text-sm font-medium">Semester (required)</span>
          <Input name="semester" maxLength={60} required />
        </label>
        <fieldset className="space-y-3">
          <legend className="text-sm font-medium">Semester goals (required)</legend>
          <div className="flex flex-wrap gap-4 text-sm">
            <label className="flex items-center gap-2">
              <input
                type="radio"
                name="importMethod"
                value="file"
                checked={method === "file"}
                onChange={() => setMethod("file")}
              />
              Upload a file
            </label>
            <label className="flex items-center gap-2">
              <input
                type="radio"
                name="importMethod"
                value="text"
                checked={method === "text"}
                onChange={() => setMethod("text")}
              />
              Paste outline text
            </label>
          </div>
          {method === "file" ? (
            <label className="block space-y-1.5">
              <span className="text-sm">Text PDF, DOCX, TXT or Markdown · up to 20 MB</span>
              <Input type="file" name="file" accept=".pdf,.docx,.txt,.md" required />
            </label>
          ) : (
            <label className="block space-y-1.5">
              <span className="text-sm">Course outline</span>
              <Textarea className="min-h-36 resize-y" name="text" maxLength={40000} required />
            </label>
          )}
        </fieldset>
        {create.isError ? (
          <FeedbackBlock
            title="Could not import the outline"
            description={getErrorMessage(create.error)}
            tone="error"
          />
        ) : null}
        <Button disabled={create.isPending} type="submit" variant="brand">
          {create.isPending ? "Importing..." : "Import semester goals"}
        </Button>
      </form>
    </PageScaffold>
  );
}

export function SemesterCoursePage() {
  const { courseId = "" } = useParams();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const courseQuery = useQuery({
    queryKey: semesterQueryKeys.course(courseId),
    queryFn: () => getSemesterCourse(courseId),
    refetchInterval: (query) => (isWorking(query.state.data?.status) ? 1500 : false),
  });
  const task = useMutation({
    mutationFn: (name: "goal-jobs" | "outline-jobs") => startSemesterTask(courseId, name),
    onSuccess: (course) => {
      queryClient.setQueryData(semesterQueryKeys.course(courseId), course);
      void queryClient.invalidateQueries({ queryKey: semesterQueryKeys.list, exact: true });
    },
  });
  const open = useMutation({
    mutationFn: (week: number) => openCourseWeek(courseId, week),
    onSuccess: (project) => {
      void queryClient.invalidateQueries({ queryKey: queryKeys.projects });
      void queryClient.invalidateQueries({ queryKey: semesterQueryKeys.course(courseId) });
      navigate(`/projects/${project.id}`);
    },
  });
  const course = courseQuery.data;
  if (!course) {
    return (
      <PageScaffold>
        {courseQuery.isError ? (
          <FeedbackBlock
            title="Could not load the course"
            description={getErrorMessage(courseQuery.error)}
            tone="error"
          />
        ) : (
          <LoadingBlock label="Loading course..." />
        )}
      </PageScaffold>
    );
  }

  return (
    <PageScaffold sectionClassName="space-y-5">
      <header className="space-y-1">
        <Link className="text-sm text-muted-foreground underline" to="/courses">
          Semester courses
        </Link>
        <h1 className="break-words text-2xl font-semibold">{course.name}</h1>
        <p className="text-sm text-muted-foreground">{course.semester}</p>
      </header>
      <p className="text-sm font-medium" role="status">
        {statusLabels[course.status]}
      </p>
      {isWorking(course.status) ? (
        <progress aria-label={statusLabels[course.status]} className="block w-full max-w-sm" />
      ) : null}
      {course.errorMessage || task.isError || open.isError || courseQuery.isError ? (
        <FeedbackBlock
          title="Could not complete the request"
          description={getErrorMessage(
            task.error ?? open.error ?? courseQuery.error,
            course.errorMessage ?? undefined,
          )}
          tone="error"
        />
      ) : null}
      <section aria-labelledby="semester-goals-heading" className="ew-detail-panel space-y-3">
        <h2 id="semester-goals-heading" className="text-lg font-medium">
          Semester goals
        </h2>
        {course.goals?.objectives.length ? (
          <ul className="list-disc space-y-1 pl-5 text-sm">
            {course.goals.objectives.map((objective, index) => (
              <li key={index}>{objective}</li>
            ))}
          </ul>
        ) : null}
        {course.goals?.weeks.length && course.status !== "READY" ? (
          <ul className="space-y-1 text-sm">
            {course.goals.weeks.map((week) => (
              <li key={week.week}>
                Week {week.week} · {week.topic}
              </li>
            ))}
          </ul>
        ) : null}
        <details className="text-sm">
          <summary className="cursor-pointer font-medium">
            Imported outline · {course.sourceName}
          </summary>
          <p className="mt-2 max-h-72 overflow-y-auto whitespace-pre-wrap break-words text-muted-foreground">
            {course.sourceText}
          </p>
        </details>
        {course.status === "PARSE_FAILED" ? (
          <Button disabled={task.isPending} onClick={() => task.mutate("goal-jobs")} type="button">
            Retry reading goals
          </Button>
        ) : null}
        {course.status === "REVIEW" || course.status === "DRAFT_FAILED" ? (
          <Button
            disabled={task.isPending}
            onClick={() => task.mutate("outline-jobs")}
            type="button"
            variant="brand"
          >
            {course.status === "REVIEW"
              ? "Confirm goals and draft all 16 outlines"
              : "Retry drafting outlines"}
          </Button>
        ) : null}
      </section>
      <CourseLibraryPanel course={course} />
      {course.status === "READY" ? (
        <section aria-labelledby="weekly-outlines-heading" className="ew-detail-panel space-y-3">
          <h2 id="weekly-outlines-heading" className="text-lg font-medium">
            Weekly lesson outlines
          </h2>
          <ol className="divide-y">
            {course.weeks.map((week) => (
              <li
                className="flex flex-wrap items-center justify-between gap-3 py-3"
                key={week.week}
              >
                <span className="min-w-0">
                  <span className="block text-xs text-muted-foreground">Week {week.week}</span>
                  <span className="block break-words font-medium">{week.topic}</span>
                </span>
                <div className="flex flex-wrap items-center gap-2">
                  <StatusBadge label={week.edited ? "Edited" : "AI draft"} tone="neutral" />
                  <Button
                    aria-label={`Prepare week ${week.week}: ${week.topic}`}
                    disabled={open.isPending}
                    onClick={() => open.mutate(week.week)}
                    size="sm"
                    type="button"
                    variant="outline"
                  >
                    {open.isPending && open.variables === week.week
                      ? "Opening..."
                      : "Prepare lesson"}
                  </Button>
                </div>
              </li>
            ))}
          </ol>
        </section>
      ) : null}
    </PageScaffold>
  );
}
