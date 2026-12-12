package com.teachingagent.mcp.ppt;

import com.teachingagent.mcp.common.GenerationToolModels;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("mcp")
public class PptGenerationMcpTools {

    private final PptGenerationBackendClient backendClient;

    public PptGenerationMcpTools(PptGenerationBackendClient backendClient) {
        this.backendClient = backendClient;
    }

    @Tool(name = "create_ppt_generation_job", description = "Create a PPT generation job for an existing project by wrapping the backend generation job API.")
    public GenerationToolModels.CreateGenerationJobResult createPptGenerationJob(
            @ToolParam(description = "Existing project ID.", required = true) String projectId,
            @ToolParam(description = "Presentation title.", required = true) String title,
            @ToolParam(description = "Optional subject value written into contentProfile.subject.", required = false) String subject,
            @ToolParam(description = "Optional grade value written into contentProfile.grade.", required = false) String grade,
            @ToolParam(description = "Optional lesson title written into contentProfile.lessonTitle.", required = false) String lessonTitle) {
        return backendClient.createGenerationJob(projectId, title, subject, grade, lessonTitle);
    }

    @Tool(name = "upload_ppt_deck_source", description = "Upload a slide deck JSON source (COURSEWARE_DECK_JSON: {deckTitle, footer, slides:[{index, layout, title, slots, notes}]}) for a generation job. The tool converts it into multipart/form-data for the backend source upload API.")
    public GenerationToolModels.UploadSourceResult uploadPptDeckSource(
            @ToolParam(description = "Existing generation job ID.", required = true) String generationJobId,
            @ToolParam(description = "Deck JSON to upload. Must not be blank or exceed the configured byte limit.", required = true) String deckJson) {
        return backendClient.uploadDeckSource(generationJobId, deckJson);
    }

    @Tool(name = "get_generation_job_status", description = "Get the latest backend status for a generation job.")
    public GenerationToolModels.GenerationJobStatusResult getGenerationJobStatus(
            @ToolParam(description = "Existing generation job ID.", required = true) String generationJobId) {
        return backendClient.getGenerationJobStatus(generationJobId);
    }

    @Tool(name = "get_ppt_artifacts", description = "List artifacts produced by a generation job.")
    public GenerationToolModels.ArtifactsResult getPptArtifacts(
            @ToolParam(description = "Existing generation job ID.", required = true) String generationJobId) {
        return backendClient.getArtifacts(generationJobId);
    }

    @Tool(name = "get_ppt_download_url", description = "Get the backend signed download URL for an artifact.")
    public GenerationToolModels.DownloadUrlResult getPptDownloadUrl(
            @ToolParam(description = "Existing artifact ID.", required = true) String artifactId) {
        return backendClient.getDownloadUrl(artifactId);
    }
}
