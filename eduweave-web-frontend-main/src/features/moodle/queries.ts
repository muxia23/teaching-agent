import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { getMoodlePublication, publishToMoodle } from "@/services/api/moodle-service";
import { queryKeys } from "@/services/api/query-keys";

export function useMoodlePublicationQuery(projectId: string | undefined) {
  return useQuery({
    queryKey: projectId ? queryKeys.moodlePublication(projectId) : ["moodle", "missing"],
    queryFn: () => getMoodlePublication(projectId ?? ""),
    enabled: Boolean(projectId),
  });
}

export function usePublishToMoodleMutation(projectId: string) {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: () => publishToMoodle(projectId),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: queryKeys.moodlePublication(projectId) });
    },
  });
}
