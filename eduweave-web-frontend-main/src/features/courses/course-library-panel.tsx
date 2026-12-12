import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useNavigate } from "react-router-dom";

import { FeedbackBlock } from "@/components/app/feedback-block";
import { Button } from "@/components/ui/button";
import { getErrorMessage } from "@/services/api/api-error";
import { listProjectMaterials } from "@/services/api/materials-service";
import { queryKeys } from "@/services/api/query-keys";
import {
  openCourseLibrary,
  semesterQueryKeys,
  type CourseDetail,
} from "@/services/api/semester-course-service";

/** Link to the materials page of a course library; its back button returns to the course. */
export function courseLibraryMaterialsPath(libraryProjectId: string, courseId: string) {
  return `/projects/${libraryProjectId}/materials?course=${encodeURIComponent(courseId)}`;
}

export function summarizeLibrary(statuses: string[]) {
  const parsed = statuses.filter((status) => status === "PARSED").length;
  const waiting = statuses.filter((status) => status === "UPLOADED" || status === "PARSING").length;
  const failed = statuses.filter((status) => status === "FAILED").length;
  if (statuses.length === 0) {
    return "No course materials yet.";
  }
  const parts = [`${parsed} of ${statuses.length} ready to search`];
  if (waiting > 0) {
    parts.push(`${waiting} not read yet`);
  }
  if (failed > 0) {
    parts.push(`${failed} could not be read`);
  }
  return `${parts.join(" · ")}.`;
}

export function CourseLibraryPanel({ course }: { course: CourseDetail }) {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const libraryId = course.libraryProjectId;
  const materials = useQuery({
    queryKey: queryKeys.materials(libraryId ?? ""),
    queryFn: () => listProjectMaterials(libraryId ?? "", { page: 1, pageSize: 100 }),
    enabled: Boolean(libraryId),
  });
  const open = useMutation({
    mutationFn: () => openCourseLibrary(course.id),
    onSuccess: (library) => {
      void queryClient.invalidateQueries({ queryKey: semesterQueryKeys.course(course.id) });
      navigate(courseLibraryMaterialsPath(library.id, course.id));
    },
  });
  const items = materials.data?.items ?? [];

  return (
    <section aria-labelledby="course-library-heading" className="ew-detail-panel space-y-3">
      <h2 id="course-library-heading" className="text-lg font-medium">
        Course materials
      </h2>
      <p className="text-sm text-muted-foreground">
        Upload textbooks, past slides and notes once. Every lesson of this course searches them for
        passages that match its week.
      </p>
      {libraryId && materials.isSuccess ? (
        <>
          <p className="text-sm font-medium" role="status">
            {summarizeLibrary(items.map((item) => item.parseStatus))}
          </p>
          {items.length > 0 ? (
            <ul className="list-disc space-y-1 pl-5 text-sm">
              {items.slice(0, 5).map((item) => (
                <li className="break-words" key={item.id}>
                  {item.title}
                </li>
              ))}
              {items.length > 5 ? <li>and {items.length - 5} more</li> : null}
            </ul>
          ) : null}
        </>
      ) : null}
      {materials.isError || open.isError ? (
        <FeedbackBlock
          title="Could not open the course materials"
          description={getErrorMessage(open.error ?? materials.error)}
          tone="error"
        />
      ) : null}
      <Button
        disabled={open.isPending}
        onClick={() =>
          libraryId ? navigate(courseLibraryMaterialsPath(libraryId, course.id)) : open.mutate()
        }
        type="button"
        variant="outline"
      >
        {open.isPending ? "Opening..." : items.length > 0 ? "Manage course materials" : "Add course materials"}
      </Button>
    </section>
  );
}
