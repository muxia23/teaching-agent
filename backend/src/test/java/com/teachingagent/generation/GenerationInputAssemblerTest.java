package com.teachingagent.generation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.fragment.entity.FragmentEntity;
import com.teachingagent.generation.dto.GenerationInputContext;
import com.teachingagent.generation.dto.SourceSelectionResolutionResult;
import com.teachingagent.generation.entity.GenerationJobEntity;
import com.teachingagent.generation.service.GenerationInputAssembler;
import com.teachingagent.material.entity.MaterialEntity;
import com.teachingagent.project.entity.ProjectEntity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GenerationInputAssemblerTest {

    private final GenerationInputAssembler assembler = new GenerationInputAssembler();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shouldAssembleGenerationInputContextAndSelectionSummary() throws Exception {
        SourceSelectionResolutionResult resolutionResult = new SourceSelectionResolutionResult(
                List.of(material("mat_1")),
                List.of(fragment("frag_1")),
                List.of(),
                List.of(),
                List.of("mat_1"),
                List.of("frag_1"),
                List.of(),
                1,
                0,
                List.of("fragment search fallback to DB"),
                false,
                false,
                true,
                "古诗",
                true,
                true,
                "DB_FALLBACK"
        );

        GenerationInputContext context = assembler.assemble(
                project("proj_1"),
                generationJob("gj_1"),
                objectMapper.readTree("{\"lessonTitle\":\"古诗\",\"subject\":\"语文\"}"),
                objectMapper.readTree("{\"includeAgenda\":true}"),
                resolutionResult
        );

        assertThat(context.project().getId()).isEqualTo("proj_1");
        assertThat(context.generationJob().getId()).isEqualTo("gj_1");
        assertThat(context.selectedMaterials()).hasSize(1);
        assertThat(context.selectedFragments()).hasSize(1);
        assertThat(context.selectedTranscriptSegmentIds()).isEmpty();
        assertThat(context.selectionSummary().materialIds()).containsExactly("mat_1");
        assertThat(context.selectionSummary().fragmentIds()).containsExactly("frag_1");
        assertThat(context.selectionSummary().transcriptionSessionIds()).isEmpty();
        assertThat(context.selectionSummary().transcriptSegmentIds()).isEmpty();
        assertThat(context.selectionSummary().keywordRecallUsed()).isTrue();
        assertThat(context.selectionSummary().resolutionMode()).isEqualTo("KEYWORD_RECALL");
        assertThat(context.selectionSummary().totalSourceCount()).isEqualTo(2);
        assertThat(context.selectionSummary().warnings()).containsExactly("fragment search fallback to DB");
    }

    private ProjectEntity project(String id) {
        ProjectEntity entity = new ProjectEntity();
        entity.setId(id);
        return entity;
    }

    private GenerationJobEntity generationJob(String id) {
        GenerationJobEntity entity = new GenerationJobEntity();
        entity.setId(id);
        return entity;
    }

    private MaterialEntity material(String id) {
        MaterialEntity entity = new MaterialEntity();
        entity.setId(id);
        entity.setProjectId("proj_1");
        return entity;
    }

    private FragmentEntity fragment(String id) {
        FragmentEntity entity = new FragmentEntity();
        entity.setId(id);
        entity.setProjectId("proj_1");
        entity.setMaterialId("mat_1");
        return entity;
    }
}
