package com.teachingagent.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.ai.dto.AiAnimationGenerateRequest;
import com.teachingagent.ai.dto.AiCoursewareGenerateRequest;
import com.teachingagent.ai.dto.AiFragmentSummary;
import com.teachingagent.ai.dto.AiGameGenerateRequest;
import com.teachingagent.ai.dto.AiGenerationSummary;
import com.teachingagent.ai.dto.AiMaterialSummary;
import com.teachingagent.ai.dto.AiProjectSummary;
import com.teachingagent.ai.dto.AiStyleRequirements;
import com.teachingagent.ai.dto.AiTranscriptSegmentSummary;
import com.teachingagent.generation.dto.GenerationInputContext;
import com.teachingagent.generation.entity.GenerationJobEntity;
import com.teachingagent.material.entity.MaterialEntity;
import com.teachingagent.material.enums.MaterialParseStatus;
import com.teachingagent.project.entity.ProjectEntity;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class AiRequestAssembler {

    private final ObjectMapper objectMapper;

    public AiRequestAssembler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public AiCoursewareGenerateRequest toCoursewareRequest(GenerationInputContext context) {
        return new AiCoursewareGenerateRequest(
                project(context.project()),
                generation(context),
                context.contentProfile(),
                context.renderOptions(),
                materials(context),
                fragments(context),
                transcripts(context),
                style("SLIDE_DECK_JSON", context.contentProfile(), context.renderOptions(), context.project())
        );
    }

    public AiGameGenerateRequest toGameRequest(GenerationInputContext context) {
        return new AiGameGenerateRequest(
                project(context.project()),
                generation(context),
                context.contentProfile(),
                context.renderOptions(),
                materials(context),
                fragments(context),
                transcripts(context),
                style("GAME_SPEC_JSON", context.contentProfile(), context.renderOptions(), context.project())
        );
    }

    public AiAnimationGenerateRequest toAnimationRequest(GenerationInputContext context) {
        return new AiAnimationGenerateRequest(
                project(context.project()),
                generation(context),
                context.contentProfile(),
                context.renderOptions(),
                materials(context),
                fragments(context),
                transcripts(context),
                style("ANIMATION_SPEC_JSON", context.contentProfile(), context.renderOptions(), context.project())
        );
    }

    private AiProjectSummary project(ProjectEntity project) {
        return new AiProjectSummary(
                project.getId(),
                project.getName(),
                project.getSubject(),
                project.getGradeLevel(),
                project.getSemester(),
                project.getChapterTitle(),
                project.getDescription(),
                splitTags(project.getTags())
        );
    }

    private AiGenerationSummary generation(GenerationInputContext context) {
        GenerationJobEntity job = context.generationJob();
        return new AiGenerationSummary(
                job.getId(),
                job.getJobType(),
                job.getOutputType(),
                job.getTitle(),
                job.getStatus(),
                job.getCreatedBy(),
                context.selectionSummary()
        );
    }

    private List<AiMaterialSummary> materials(GenerationInputContext context) {
        return context.selectedMaterials().stream()
                .map(this::material)
                .toList();
    }

    private AiMaterialSummary material(MaterialEntity material) {
        return new AiMaterialSummary(
                material.getId(),
                material.getMaterialType(),
                material.getTitle(),
                material.getFileName(),
                material.getFileType(),
                material.getMimeType(),
                material.getLanguage(),
                MaterialParseStatus.toContractValue(material.getParseStatus()),
                material.getDescription(),
                splitTags(material.getTags()),
                material.getPageCount(),
                material.getSlideCount(),
                material.getDurationSeconds()
        );
    }

    private List<AiFragmentSummary> fragments(GenerationInputContext context) {
        return context.selectedFragments().stream()
                .map(fragment -> new AiFragmentSummary(
                        fragment.getId(),
                        fragment.getMaterialId(),
                        fragment.getMaterialTitle(),
                        fragment.getSourceType(),
                        fragment.getFragmentType(),
                        fragment.getSequenceNo(),
                        fragment.getSnippet(),
                        fragment.getContentSummary(),
                        fragment.getContentText(),
                        fragment.getAnchorJson(),
                        fragment.getLocationLabel(),
                        fragment.getPageNumber(),
                        fragment.getSlideNumber(),
                        fragment.getTimestampStartMs(),
                        fragment.getTimestampEndMs(),
                        fragment.getScore()
                ))
                .toList();
    }

    private List<AiTranscriptSegmentSummary> transcripts(GenerationInputContext context) {
        if (context.selectedTranscriptSegmentIds() == null || context.selectedTranscriptSegmentIds().isEmpty()) {
            return List.of();
        }
        return List.of();
    }

    private AiStyleRequirements style(String targetFormat, JsonNode contentProfile, JsonNode renderOptions, ProjectEntity project) {
        return new AiStyleRequirements(
                targetFormat,
                firstText(contentProfile, "language", "lang", "outputLanguage"),
                project == null ? null : project.getGradeLevel(),
                firstText(contentProfile, "tone", "styleTone"),
                firstText(renderOptions, "lengthHint", "pageLength", "slideCountHint"),
                firstText(renderOptions, "extraInstructions", "instruction", "notes")
        );
    }

    private String firstText(JsonNode node, String... fields) {
        if (node == null) {
            return null;
        }
        for (String field : fields) {
            JsonNode child = node.get(field);
            if (child != null && !child.isNull()) {
                String value = child.asText();
                if (value != null && !value.isBlank()) {
                    return value;
                }
            }
        }
        return null;
    }

    private List<String> splitTags(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            try {
                JsonNode node = objectMapper.readTree(trimmed);
                if (node.isArray()) {
                    return objectMapper.convertValue(node, objectMapper.getTypeFactory().constructCollectionType(List.class, String.class));
                }
            } catch (Exception ignored) {
                // Fallback to comma split.
            }
        }
        return List.of(trimmed.split(","))
                .stream()
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .toList();
    }
}
