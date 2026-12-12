import { m } from "motion/react";

import { FeedbackBlock } from "@/components/app/feedback-block";
import { LoadingBlock } from "@/components/app/loading-block";
import { ewStaggerContainerVariants, ewStaggerItemVariants } from "@/components/app/motion-presets";
import { PageScaffold, PageSplitLayout } from "@/components/app/page-scaffold";
import { KnowledgeCard, KnowledgeCreateCard } from "@/components/ui/knowledge-card";
import { getKnowledgeUpdatedLabel } from "@/features/knowledge/knowledge-data";
import { useKnowledgeBasesQuery } from "@/features/knowledge/queries";

export function KnowledgePage() {
  const knowledgeBasesQuery = useKnowledgeBasesQuery();
  const knowledgeBases = knowledgeBasesQuery.data ?? [];

  return (
    <PageScaffold density="relaxed">
      <PageSplitLayout
        className="xl:grid-cols-[220px_minmax(0,560px)]"
        leading={
          <div>
            <h1 className="text-[48px] font-bold leading-none tracking-[-0.05em] text-foreground">
              Course library
            </h1>
          </div>
        }
        trailing={
          <m.div
            animate="show"
            className="w-full max-w-[560px] space-y-4"
            initial="hidden"
            variants={ewStaggerContainerVariants}
          >
            {knowledgeBasesQuery.isLoading ? <LoadingBlock label="Loading course library..." /> : null}
            {knowledgeBasesQuery.isError ? (
              <FeedbackBlock
                description="Could not load the course library. Try again."
                title="Could not load the course library"
                tone="error"
              />
            ) : null}

            {!knowledgeBasesQuery.isLoading && !knowledgeBasesQuery.isError ? (
              <>
                <m.div variants={ewStaggerItemVariants}>
                  <KnowledgeCreateCard />
                </m.div>
                {knowledgeBases.map((entry) => (
                  <m.div key={entry.id} layout variants={ewStaggerItemVariants}>
                    <KnowledgeCard
                      excerpt={entry.description}
                      fileCount={entry.fileCount}
                      title={entry.title}
                      to={`/knowledge/${entry.id}`}
                      updatedLabel={getKnowledgeUpdatedLabel(entry.updatedAt)}
                    />
                  </m.div>
                ))}
              </>
            ) : null}
          </m.div>
        }
      />
    </PageScaffold>
  );
}
