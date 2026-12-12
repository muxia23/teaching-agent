package com.teachingagent.mcp.ppt;

import com.teachingagent.mcp.common.GenerationBackendClientSupport;
import com.teachingagent.mcp.common.GenerationBackendModels;
import com.teachingagent.mcp.common.GenerationToolModels;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@Profile("mcp")
public class PptGenerationBackendClient {

    private static final MediaType DECK_MEDIA_TYPE = MediaType.APPLICATION_JSON;

    private final GenerationBackendClientSupport backendClientSupport;

    public PptGenerationBackendClient(GenerationBackendClientSupport backendClientSupport) {
        this.backendClientSupport = backendClientSupport;
    }

    public GenerationToolModels.CreateGenerationJobResult createGenerationJob(String projectId,
                                                                              String title,
                                                                              String subject,
                                                                              String grade,
                                                                              String lessonTitle) {
        GenerationBackendModels.GenerationJobResponse job = backendClientSupport.createGenerationJob(
                "create_ppt_generation_job",
                projectId,
                title,
                "COURSEWARE",
                buildContentProfile(subject, grade, lessonTitle)
        );
        return new GenerationToolModels.CreateGenerationJobResult(
                job.id(),
                job.status(),
                job.title()
        );
    }

    public GenerationToolModels.UploadSourceResult uploadDeckSource(String generationJobId, String deckJson) {
        GenerationBackendModels.GenerationSourceResponse source = backendClientSupport.uploadTextSource(
                "upload_ppt_deck_source",
                generationJobId,
                "deckJson",
                deckJson,
                "COURSEWARE_DECK_JSON",
                "courseware-deck.json",
                DECK_MEDIA_TYPE
        );
        return new GenerationToolModels.UploadSourceResult(
                source.id(),
                source.generationJobId(),
                source.sourceType(),
                source.status(),
                source.fileName()
        );
    }

    public GenerationToolModels.GenerationJobStatusResult getGenerationJobStatus(String generationJobId) {
        GenerationBackendModels.GenerationJobResponse job = backendClientSupport.getGenerationJob(
                "get_generation_job_status",
                generationJobId
        );
        return toStatusResult(job);
    }

    public GenerationToolModels.ArtifactsResult getArtifacts(String generationJobId) {
        GenerationBackendModels.PageResultResponse<GenerationBackendModels.ArtifactResponse> page = backendClientSupport.getArtifacts(
                "get_ppt_artifacts",
                generationJobId
        );
        return toArtifactsResult(page);
    }

    public GenerationToolModels.DownloadUrlResult getDownloadUrl(String artifactId) {
        GenerationBackendModels.AccessLinkResponse link = backendClientSupport.getDownloadUrl(
                "get_ppt_download_url",
                artifactId
        );
        OffsetDateTime expiresAt = link.expiresAt() != null ? link.expiresAt() : link.expireAt();
        return new GenerationToolModels.DownloadUrlResult(link.url(), expiresAt, link.provider());
    }

    private Map<String, String> buildContentProfile(String subject, String grade, String lessonTitle) {
        Map<String, String> contentProfile = new LinkedHashMap<>();
        contentProfile.put("subject", subject);
        contentProfile.put("grade", grade);
        contentProfile.put("lessonTitle", lessonTitle);
        return contentProfile;
    }

    private GenerationToolModels.GenerationJobStatusResult toStatusResult(GenerationBackendModels.GenerationJobResponse job) {
        return new GenerationToolModels.GenerationJobStatusResult(
                job.id(),
                job.status(),
                job.progress(),
                job.resultSummary(),
                job.createdAt(),
                job.updatedAt()
        );
    }

    private GenerationToolModels.ArtifactsResult toArtifactsResult(
            GenerationBackendModels.PageResultResponse<GenerationBackendModels.ArtifactResponse> page) {
        List<GenerationToolModels.ArtifactItem> items = page.items().stream()
                .map(item -> new GenerationToolModels.ArtifactItem(
                        item.id(),
                        item.artifactType(),
                        item.fileName(),
                        item.status(),
                        item.previewSupported(),
                        item.createdAt(),
                        item.updatedAt()
                ))
                .toList();
        long total = page.pageInfo() == null ? items.size() : page.pageInfo().total();
        return new GenerationToolModels.ArtifactsResult(items, total);
    }
}
