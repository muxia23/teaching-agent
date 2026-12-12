package com.teachingagent.generation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.fragment.entity.FragmentEntity;
import com.teachingagent.fragment.repository.FragmentRepository;
import com.teachingagent.generation.dto.SourceSelectionResolutionResult;
import com.teachingagent.generation.service.CourseLibrarySearch;
import com.teachingagent.generation.service.GenerationSourceSelectionResolver;
import com.teachingagent.infra.adapter.SearchAdapter;
import com.teachingagent.material.entity.MaterialEntity;
import com.teachingagent.material.repository.MaterialRepository;
import com.teachingagent.project.entity.ProjectEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GenerationSourceSelectionResolverTest {

    @Mock
    private MaterialRepository materialRepository;
    @Mock
    private FragmentRepository fragmentRepository;
    @Mock
    private SearchAdapter searchAdapter;
    @Mock
    private CourseLibrarySearch courseLibrary;

    private GenerationSourceSelectionResolver resolver;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        resolver = new GenerationSourceSelectionResolver(
                materialRepository,
                fragmentRepository,
                searchAdapter,
                courseLibrary
        );
    }

    @Test
    void shouldResolveExplicitFragmentIds() throws Exception {
        when(fragmentRepository.findByIds(List.of("frag_1"))).thenReturn(List.of(fragment("frag_1", "proj_1", "mat_1")));

        SourceSelectionResolutionResult result = resolver.resolve(project("proj_1"), json("""
                {
                  "fragmentIds":["frag_1"]
                }
                """));

        assertThat(result.resolvedFragmentIds()).containsExactly("frag_1");
        assertThat(result.totalFragmentCount()).isEqualTo(1);
    }

    @Test
    void shouldResolveFragmentsFromMaterialIdsAndKeyword() throws Exception {
        when(materialRepository.findByIds(List.of("mat_1"))).thenReturn(List.of(material("mat_1", "proj_1")));
        when(fragmentRepository.searchForSelection("proj_1", "古诗", List.of("mat_1"), 5))
                .thenReturn(List.of(fragment("frag_2", "proj_1", "mat_1")));

        SourceSelectionResolutionResult result = resolver.resolve(project("proj_1"), json("""
                {
                  "materialIds":["mat_1"],
                  "keyword":"古诗",
                  "maxFragments":5
                }
                """));

        assertThat(result.resolvedMaterialIds()).containsExactly("mat_1");
        assertThat(result.resolvedFragmentIds()).containsExactly("frag_2");
        assertThat(result.keywordRecallUsed()).isTrue();
    }

    @Test
    void shouldIncludeLinkedPassagesWhenKeywordMisses() throws Exception {
        when(materialRepository.findByIds(List.of("mat_1"))).thenReturn(List.of(material("mat_1", "proj_1")));
        when(fragmentRepository.searchForSelection("proj_1", "Hash tables", List.of("mat_1"), 20))
                .thenReturn(List.of());
        FragmentEntity passage = fragment("frag_3", "proj_1", "mat_1");
        when(fragmentRepository.searchForSelection("proj_1", null, List.of("mat_1"), 20))
                .thenReturn(List.of(passage));

        SourceSelectionResolutionResult result = resolver.resolve(project("proj_1"), json("""
                {
                  "materialIds":["mat_1"],
                  "keyword":"Hash tables"
                }
                """));

        assertThat(result.resolvedFragmentIds()).containsExactly("frag_3");
        assertThat(result.warnings()).contains("Linked material passages were included.");
    }

    @Test
    void shouldRejectTranscriptSessionSelection() {
        assertThatThrownBy(() -> resolver.resolve(project("proj_1"), json("""
                {
                  "transcriptionSessionIds":["trs_1"]
                }
                """)))
                .isInstanceOf(AppException.class)
                .hasMessage("Transcript selection is not supported.");
    }

    @Test
    void shouldRejectTranscriptSegmentSelection() {
        assertThatThrownBy(() -> resolver.resolve(project("proj_1"), json("""
                {
                  "transcriptSegmentIds":["seg_1"]
                }
                """)))
                .isInstanceOf(AppException.class)
                .hasMessage("Transcript selection is not supported.");
    }

    @Test
    void shouldAllowEmptyTranscriptLists() throws Exception {
        when(fragmentRepository.findByIds(List.of("frag_1"))).thenReturn(List.of(fragment("frag_1", "proj_1", "mat_1")));

        SourceSelectionResolutionResult result = resolver.resolve(project("proj_1"), json("""
                {
                  "fragmentIds":["frag_1"],
                  "transcriptionSessionIds":[],
                  "transcriptSegmentIds":[]
                }
                """));

        assertThat(result.resolvedFragmentIds()).containsExactly("frag_1");
        assertThat(result.selectedTranscriptionSessionIds()).isEmpty();
        assertThat(result.selectedTranscriptSegmentIds()).isEmpty();
        assertThat(result.resolvedTranscriptSegmentIds()).isEmpty();
        assertThat(result.totalTranscriptCount()).isZero();
    }

    @Test
    void shouldRejectEmptySourceSelection() {
        assertThatThrownBy(() -> resolver.resolve(project("proj_1"), null))
                .isInstanceOf(AppException.class);
    }

    @Test
    void shouldRejectSelectionWithoutEffectiveSources() throws Exception {
        when(fragmentRepository.searchForSelection("proj_1", "古诗", List.of(), 20)).thenReturn(List.of());

        assertThatThrownBy(() -> resolver.resolve(project("proj_1"), json("""
                {
                  "keyword":"古诗"
                }
                """)))
                .isInstanceOf(AppException.class);
    }

    private JsonNode json(String value) throws Exception {
        return objectMapper.readTree(value);
    }

    @Test
    void lessonOfACourseUsesCourseLibraryPassagesWhenNothingIsSelected() throws Exception {
        when(courseLibrary.libraryProjectId("proj_1")).thenReturn("proj_lib");
        when(courseLibrary.find("proj_1", null)).thenReturn(List.of(fragment("frag_lib", "proj_lib", "mat_lib")));

        SourceSelectionResolutionResult result = resolver.resolve(project("proj_1"), json("""
                {"mode":"AI_AUTO"}
                """));

        assertThat(result.resolvedFragmentIds()).containsExactly("frag_lib");
        assertThat(result.aiAutoMode()).isTrue();
        assertThat(result.warnings()).containsExactly("Course library passages were included.");
    }

    @Test
    void lessonCanSelectACourseLibraryMaterialAndAddsLibraryPassages() throws Exception {
        when(courseLibrary.libraryProjectId("proj_1")).thenReturn("proj_lib");
        when(materialRepository.findByIds(List.of("mat_lib"))).thenReturn(List.of(material("mat_lib", "proj_lib")));
        when(fragmentRepository.searchForSelection("proj_lib", null, List.of("mat_lib"), 20))
                .thenReturn(List.of(fragment("frag_a", "proj_lib", "mat_lib")));
        when(courseLibrary.find("proj_1", null)).thenReturn(List.of(
                fragment("frag_a", "proj_lib", "mat_lib"), fragment("frag_b", "proj_lib", "mat_lib")));

        SourceSelectionResolutionResult result = resolver.resolve(project("proj_1"), json("""
                {"materialIds":["mat_lib"]}
                """));

        assertThat(result.resolvedFragmentIds()).containsExactly("frag_a", "frag_b");
    }

    @Test
    void courseLibraryCanBeTurnedOff() throws Exception {
        when(courseLibrary.libraryProjectId("proj_1")).thenReturn("proj_lib");

        SourceSelectionResolutionResult result = resolver.resolve(project("proj_1"), json("""
                {"mode":"AI_AUTO","includeCourseLibrary":false}
                """));

        assertThat(result.resolvedFragmentIds()).isEmpty();
    }

    private ProjectEntity project(String projectId) {
        ProjectEntity entity = new ProjectEntity();
        entity.setId(projectId);
        entity.setOwnerId("usr_1001");
        return entity;
    }

    private MaterialEntity material(String id, String projectId) {
        MaterialEntity entity = new MaterialEntity();
        entity.setId(id);
        entity.setProjectId(projectId);
        entity.setTitle("教材");
        return entity;
    }

    private FragmentEntity fragment(String id, String projectId, String materialId) {
        FragmentEntity entity = new FragmentEntity();
        entity.setId(id);
        entity.setProjectId(projectId);
        entity.setMaterialId(materialId);
        entity.setCreatedAt(OffsetDateTime.parse("2026-03-24T10:00:00Z"));
        return entity;
    }
}
