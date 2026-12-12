package com.teachingagent.fragment;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.fragment.entity.FragmentEntity;
import com.teachingagent.fragment.repository.FragmentRepository;
import com.teachingagent.fragment.service.FragmentPersistenceService;
import com.teachingagent.infra.adapter.ElasticsearchSearchAdapter;
import com.teachingagent.infra.adapter.ParseEngineAdapter;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.material.entity.MaterialEntity;
import com.teachingagent.parse.entity.ParseJobEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FragmentPersistenceServiceTest {

    @Mock
    private FragmentRepository fragmentRepository;
    @Mock
    private TimeProvider timeProvider;
    @Mock
    private ElasticsearchSearchAdapter elasticsearchSearchAdapter;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shouldDeleteSearchDocumentsByMaterialScopeEvenWhenDatabaseAlreadyLooksClean() {
        OffsetDateTime now = OffsetDateTime.parse("2026-03-18T14:00:00+08:00");
        when(timeProvider.now()).thenReturn(now);
        when(fragmentRepository.listByParseJobId("pj_new")).thenReturn(List.of());
        when(fragmentRepository.listByMaterialIds(List.of("mat_1"))).thenReturn(List.of());

        FragmentPersistenceService service = new FragmentPersistenceService(
                fragmentRepository,
                timeProvider,
                objectMapper,
                elasticsearchSearchAdapter
        );

        ParseJobEntity parseJob = new ParseJobEntity();
        parseJob.setId("pj_new");
        parseJob.setProjectId("proj_1");

        MaterialEntity material = new MaterialEntity();
        material.setId("mat_1");
        material.setTitle("Material");

        ParseEngineAdapter.ParsedFragment parsedFragment = new ParseEngineAdapter.ParsedFragment(
                "mat_1",
                "DOCX",
                "PARAGRAPH",
                1,
                "content",
                "summary",
                "{\"paragraphIndex\":1,\"orderIndex\":1}",
                4
        );

        int saved = service.persistForParseJob(parseJob, List.of(material), List.of(parsedFragment));

        assertThat(saved).isEqualTo(1);
        verify(elasticsearchSearchAdapter).deleteFragmentsByProjectAndMaterialIds("proj_1", List.of("mat_1"));
        verify(elasticsearchSearchAdapter, never()).deleteFragments(anyCollection());

        ArgumentCaptor<FragmentEntity> savedEntity = ArgumentCaptor.forClass(FragmentEntity.class);
        verify(fragmentRepository).save(savedEntity.capture());
        assertThat(savedEntity.getValue().getMaterialId()).isEqualTo("mat_1");
        assertThat(savedEntity.getValue().getParseJobId()).isEqualTo("pj_new");
        assertThat(savedEntity.getValue().getCreatedAt()).isEqualTo(now);
    }

    @Test
    void shouldPopulateBlockIndexFromOcrAnchorJson() {
        OffsetDateTime now = OffsetDateTime.parse("2026-03-20T09:00:00+08:00");
        when(timeProvider.now()).thenReturn(now);
        when(fragmentRepository.listByParseJobId("pj_ocr")).thenReturn(List.of());
        when(fragmentRepository.listByMaterialIds(List.of("mat_img"))).thenReturn(List.of());

        FragmentPersistenceService service = new FragmentPersistenceService(
                fragmentRepository,
                timeProvider,
                objectMapper,
                elasticsearchSearchAdapter
        );

        ParseJobEntity parseJob = new ParseJobEntity();
        parseJob.setId("pj_ocr");
        parseJob.setProjectId("proj_1");

        MaterialEntity material = new MaterialEntity();
        material.setId("mat_img");
        material.setTitle("Image Material");

        ParseEngineAdapter.ParsedFragment parsedFragment = new ParseEngineAdapter.ParsedFragment(
                "mat_img",
                "IMAGE",
                "OCR_TEXT",
                1,
                "JAVA OCR",
                "JAVA OCR",
                "{\"elementType\":\"ocr_block\",\"blockIndex\":3,\"imageIndex\":1,\"orderIndex\":3}",
                4
        );

        int saved = service.persistForParseJob(parseJob, List.of(material), List.of(parsedFragment));

        assertThat(saved).isEqualTo(1);

        ArgumentCaptor<FragmentEntity> savedEntity = ArgumentCaptor.forClass(FragmentEntity.class);
        verify(fragmentRepository).save(savedEntity.capture());
        assertThat(savedEntity.getValue().getAnchorType()).isEqualTo("OCR_BLOCK");
        assertThat(savedEntity.getValue().getBlockIndex()).isEqualTo(3);
        assertThat(savedEntity.getValue().getFragmentType()).isEqualTo("OCR_TEXT");
    }

    @Test
    void shouldPopulatePageNumberFromPageIndexAnchorJson() {
        OffsetDateTime now = OffsetDateTime.parse("2026-03-21T10:00:00+08:00");
        when(timeProvider.now()).thenReturn(now);
        when(fragmentRepository.listByParseJobId("pj_scan_pdf")).thenReturn(List.of());
        when(fragmentRepository.listByMaterialIds(List.of("mat_pdf"))).thenReturn(List.of());

        FragmentPersistenceService service = new FragmentPersistenceService(
                fragmentRepository,
                timeProvider,
                objectMapper,
                elasticsearchSearchAdapter
        );

        ParseJobEntity parseJob = new ParseJobEntity();
        parseJob.setId("pj_scan_pdf");
        parseJob.setProjectId("proj_1");

        MaterialEntity material = new MaterialEntity();
        material.setId("mat_pdf");
        material.setTitle("Scanned PDF");

        ParseEngineAdapter.ParsedFragment parsedFragment = new ParseEngineAdapter.ParsedFragment(
                "mat_pdf",
                "PDF",
                "OCR_TEXT",
                2,
                "SCANNED PAGE TEXT",
                "SCANNED PAGE TEXT",
                "{\"elementType\":\"ocr_block\",\"pageIndex\":2,\"blockIndex\":1,\"orderIndex\":2}",
                8
        );

        int saved = service.persistForParseJob(parseJob, List.of(material), List.of(parsedFragment));

        assertThat(saved).isEqualTo(1);

        ArgumentCaptor<FragmentEntity> savedEntity = ArgumentCaptor.forClass(FragmentEntity.class);
        verify(fragmentRepository).save(savedEntity.capture());
        assertThat(savedEntity.getValue().getPageNumber()).isEqualTo(2);
        assertThat(savedEntity.getValue().getBlockIndex()).isEqualTo(1);
        assertThat(savedEntity.getValue().getFragmentType()).isEqualTo("OCR_TEXT");
    }
}
