package com.teachingagent.fragment;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.auth.security.CurrentUser;
import com.teachingagent.auth.security.CurrentUserContext;
import com.teachingagent.common.pagination.PageResult;
import com.teachingagent.fragment.dto.FragmentSummaryVO;
import com.teachingagent.fragment.entity.FragmentEntity;
import com.teachingagent.fragment.repository.FragmentRepository;
import com.teachingagent.fragment.service.FragmentService;
import com.teachingagent.infra.adapter.ElasticsearchSearchAdapter;
import com.teachingagent.project.entity.ProjectEntity;
import com.teachingagent.project.service.ProjectService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FragmentServiceTest {

    @Mock
    private FragmentRepository fragmentRepository;
    @Mock
    private ProjectService projectService;
    @Mock
    private ElasticsearchSearchAdapter elasticsearchSearchAdapter;

    private FragmentService fragmentService;

    @BeforeEach
    void setUp() {
        CurrentUserContext.set(new CurrentUser("usr_1001", "teacher01", "TEACHER", "张老师"));
        fragmentService = new FragmentService(
                fragmentRepository,
                projectService,
                elasticsearchSearchAdapter,
                new ObjectMapper()
        );
    }

    @AfterEach
    void tearDown() {
        CurrentUserContext.clear();
    }

    @Test
    void shouldUseElasticsearchWhenHealthy() {
        ProjectEntity project = project("proj_1");
        when(projectService.requireReadableProject("proj_1")).thenReturn(project);
        when(elasticsearchSearchAdapter.isHealthy()).thenReturn(true);
        when(elasticsearchSearchAdapter.searchFragments("proj_1", "古诗", null, null, null, "DESC", 10))
                .thenReturn(List.of(new com.teachingagent.infra.adapter.SearchAdapter.FragmentDocument(
                        "frag_1", "proj_1", "mat_1", "教材", "PARAGRAPH", "PAGE_PARAGRAPH",
                        "第 1 页 第 1 段", "古诗教学", 0.9, OffsetDateTime.parse("2026-03-24T10:00:00Z")
                )));
        when(fragmentRepository.findByIds(List.of("frag_1"))).thenReturn(List.of(fragment("frag_1", "proj_1", "mat_1")));

        PageResult<FragmentSummaryVO> result = fragmentService.searchByProject("proj_1", 1, 10, "DESC", "古诗", null, null, null);

        assertThat(result.items()).hasSize(1);
        assertThat(result.items().get(0).id()).isEqualTo("frag_1");
        verify(elasticsearchSearchAdapter).searchFragments("proj_1", "古诗", null, null, null, "DESC", 10);
        verify(fragmentRepository, never()).list(anyString(), any(), any(), any(), any(), any(), any(), anyInt(), anyInt());
    }

    @Test
    void shouldFallbackToRepositoryWhenElasticsearchUnhealthy() {
        ProjectEntity project = project("proj_1");
        when(projectService.requireReadableProject("proj_1")).thenReturn(project);
        when(elasticsearchSearchAdapter.isHealthy()).thenReturn(false);
        when(fragmentRepository.list("proj_1", "古诗", "mat_1", null, "PARAGRAPH", "PAGE_PARAGRAPH", "ASC", 1, 5))
                .thenReturn(List.of(fragment("frag_2", "proj_1", "mat_1")));
        when(fragmentRepository.count("proj_1", "古诗", "mat_1", null, "PARAGRAPH", "PAGE_PARAGRAPH")).thenReturn(1L);

        PageResult<FragmentSummaryVO> result = fragmentService.searchByProject(
                "proj_1", 1, 5, "ASC", "古诗", "mat_1", "PARAGRAPH", "PAGE_PARAGRAPH");

        assertThat(result.items()).hasSize(1);
        verify(fragmentRepository).list("proj_1", "古诗", "mat_1", null, "PARAGRAPH", "PAGE_PARAGRAPH", "ASC", 1, 5);
        verify(fragmentRepository).count("proj_1", "古诗", "mat_1", null, "PARAGRAPH", "PAGE_PARAGRAPH");
    }

    private ProjectEntity project(String id) {
        ProjectEntity entity = new ProjectEntity();
        entity.setId(id);
        entity.setOwnerId("usr_1001");
        return entity;
    }

    private FragmentEntity fragment(String id, String projectId, String materialId) {
        FragmentEntity entity = new FragmentEntity();
        entity.setId(id);
        entity.setProjectId(projectId);
        entity.setMaterialId(materialId);
        entity.setParseJobId("pj_1");
        entity.setSourceType("PDF");
        entity.setSequenceNo(1);
        entity.setMaterialTitle("教材");
        entity.setFragmentType("PARAGRAPH");
        entity.setAnchorType("PAGE_PARAGRAPH");
        entity.setLocationLabel("第 1 页 第 1 段");
        entity.setSnippet("古诗教学");
        entity.setScore(0.9);
        entity.setCreatedAt(OffsetDateTime.parse("2026-03-24T10:00:00Z"));
        entity.setUpdatedAt(OffsetDateTime.parse("2026-03-24T10:00:00Z"));
        return entity;
    }
}
