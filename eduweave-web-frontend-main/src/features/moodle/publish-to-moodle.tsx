import { FeedbackBlock } from "@/components/app/feedback-block";
import { Button } from "@/components/ui/button";
import {
  useMoodlePublicationQuery,
  usePublishToMoodleMutation,
} from "@/features/moodle/queries";
import { getErrorMessage } from "@/services/api/api-error";

export function PublishToMoodle({ projectId }: { projectId: string }) {
  const publicationQuery = useMoodlePublicationQuery(projectId);
  const publishMutation = usePublishToMoodleMutation(projectId);
  const publication = publishMutation.data ?? publicationQuery.data;

  return (
    <div className="space-y-2">
      <Button
        disabled={publishMutation.isPending}
        onClick={() => publishMutation.mutate()}
        size="sm"
        type="button"
        variant="outline"
      >
        {publishMutation.isPending ? "Publishing..." : "Publish to Moodle"}
      </Button>
      {publication?.status === "PUBLISHED" && publication.courseUrl ? (
        <p className="text-sm text-muted-foreground">
          Published to Moodle.{" "}
          <a className="underline" href={publication.courseUrl} rel="noreferrer" target="_blank">
            Open the course
          </a>
          {publication.fileNames ? ` · ${publication.fileNames}` : ""}
        </p>
      ) : null}
      {publishMutation.isError ? (
        <FeedbackBlock
          description={getErrorMessage(publishMutation.error, "Could not publish to Moodle")}
          title="Could not publish to Moodle"
          tone="error"
        />
      ) : null}
      {!publishMutation.isError && publication?.status === "FAILED" ? (
        <FeedbackBlock
          description={publication.errorMessage ?? "Could not publish to Moodle"}
          title="Could not publish to Moodle"
          tone="error"
        />
      ) : null}
    </div>
  );
}
