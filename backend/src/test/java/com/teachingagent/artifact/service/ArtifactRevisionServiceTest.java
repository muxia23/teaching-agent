package com.teachingagent.artifact.service;

import com.teachingagent.artifact.dto.ArtifactVO;
import com.teachingagent.artifact.dto.RevisionRequest;
import com.teachingagent.artifact.entity.ArtifactEntity;
import com.teachingagent.artifact.enums.ArtifactStatus;
import com.teachingagent.artifact.enums.ArtifactType;
import com.teachingagent.artifact.repository.ArtifactRepository;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.generation.entity.GenerationJobEntity;
import com.teachingagent.generation.repository.GenerationJobRepository;
import com.teachingagent.infra.adapter.MockObjectStorageAdapter;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.project.service.ProjectService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ArtifactRevisionServiceTest {

    @Mock
    private ArtifactRepository artifactRepository;
    @Mock
    private GenerationJobRepository generationJobRepository;
    @Mock
    private ProjectService projectService;
    @Mock
    private ArtifactPreferenceService artifactPreferenceService;

    private MockObjectStorageAdapter storage;
    private ArtifactRevisionService service;

    @BeforeEach
    void setUp() {
        storage = new MockObjectStorageAdapter(new TimeProvider(), "/api/v1", "");
        service = new ArtifactRevisionService(
                artifactRepository,
                generationJobRepository,
                projectService,
                new ArtifactStorageService(storage),
                new TimeProvider(),
                artifactPreferenceService,
                null,
                null
        );
    }

    @Test
    void shouldRejectBlankLessonText() {
        assertThatThrownBy(() -> service.revise("proj_1", new RevisionRequest("art_old", "   ")))
                .isInstanceOf(AppException.class)
                .hasMessage("The lesson text is empty.");
        verify(generationJobRepository, never()).save(any());
    }

    @Test
    void shouldSaveEditedSlidesAsHtmlOnly() {
        ArtifactEntity existing = readyArtifact("art_slides", ArtifactType.COURSEWARE_HTML.name(), 1);
        when(artifactRepository.findById("art_slides")).thenReturn(java.util.Optional.of(existing));
        when(artifactRepository.nextVersionNo("proj_1", "COURSEWARE")).thenReturn(2);

        List<ArtifactVO> saved = service.revise("proj_1", new RevisionRequest(
                "art_slides",
                "<p>Keep this slide</p><script>alert(1)</script><iframe src=\"https://example.test\"></iframe>"
        ));

        assertThat(saved).hasSize(1);
        assertThat(saved.get(0).artifactType()).isEqualTo("COURSEWARE_HTML");
        assertThat(saved.get(0).versionNo()).isEqualTo(2);
        String html = new String(storage.readObject(saved.get(0).storagePath()), StandardCharsets.UTF_8);
        assertThat(html).contains("Keep this slide");
        assertThat(html).doesNotContain("<script");
        assertThat(html).doesNotContain("<iframe");
        verify(artifactPreferenceService).remember(
                eq("proj_1"),
                eq(ArtifactPreferenceService.COURSEWARE),
                eq(saved.get(0).id())
        );
    }

    private ArtifactEntity readyArtifact(String id, String type, int versionNo) {
        ArtifactEntity entity = new ArtifactEntity();
        entity.setId(id);
        entity.setProjectId("proj_1");
        entity.setGenerationJobId("gj_old");
        entity.setArtifactType(type);
        entity.setFileName("lesson.html");
        entity.setMimeType("text/html");
        entity.setStatus(ArtifactStatus.READY.name());
        entity.setVersionNo(versionNo);
        return entity;
    }

    private String text(List<ArtifactVO> saved, String type) {
        return new String(bytes(saved, type), StandardCharsets.UTF_8);
    }

    private byte[] bytes(List<ArtifactVO> saved, String type) {
        ArtifactVO match = saved.stream()
                .filter(item -> type.equals(item.artifactType()))
                .findFirst()
                .orElseThrow();
        return storage.readObject(match.storagePath());
    }

    private String docxText(byte[] docx) throws Exception {
        StringBuilder xml = new StringBuilder();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(docx))) {
            while (zip.getNextEntry() != null) {
                xml.append(new String(zip.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return xml.toString();
    }
}
