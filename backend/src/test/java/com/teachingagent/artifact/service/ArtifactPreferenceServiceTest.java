package com.teachingagent.artifact.service;

import com.teachingagent.artifact.dto.VersionPreferenceRequest;
import com.teachingagent.artifact.dto.VersionPreferenceVO;
import com.teachingagent.artifact.entity.ArtifactEntity;
import com.teachingagent.artifact.entity.ArtifactPreferenceEntity;
import com.teachingagent.artifact.enums.ArtifactStatus;
import com.teachingagent.artifact.repository.ArtifactPreferenceRepository;
import com.teachingagent.artifact.repository.ArtifactRepository;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.project.entity.ProjectEntity;
import com.teachingagent.project.service.ProjectService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ArtifactPreferenceServiceTest {

    @Mock
    private ArtifactPreferenceRepository preferenceRepository;
    @Mock
    private ArtifactRepository artifactRepository;
    @Mock
    private ProjectService projectService;

    private ArtifactPreferenceService service;

    @BeforeEach
    void setUp() {
        service = new ArtifactPreferenceService(
                preferenceRepository,
                artifactRepository,
                projectService,
                new TimeProvider()
        );
    }

    @Test
    void shouldSaveASlidesPreference() {
        ProjectEntity project = new ProjectEntity();
        project.setId("proj_1");
        when(projectService.requireWritableProject("proj_1")).thenReturn(project);
        when(artifactRepository.findById("art_deck")).thenReturn(Optional.of(ready("art_deck", "proj_1", "COURSEWARE_PPTX", 2)));

        VersionPreferenceVO saved = service.save("proj_1", new VersionPreferenceRequest("COURSEWARE", "art_deck"));

        ArgumentCaptor<ArtifactPreferenceEntity> captor = ArgumentCaptor.forClass(ArtifactPreferenceEntity.class);
        verify(preferenceRepository).save(captor.capture());
        assertThat(captor.getValue().getFamily()).isEqualTo("COURSEWARE");
        assertThat(captor.getValue().getArtifactId()).isEqualTo("art_deck");
        assertThat(saved.versionNo()).isEqualTo(2);
    }

    @Test
    void shouldRejectAFileFromAnotherLesson() {
        when(projectService.requireWritableProject("proj_1")).thenReturn(new ProjectEntity());
        when(artifactRepository.findById("art_other")).thenReturn(Optional.of(ready("art_other", "proj_2", "COURSEWARE_PPTX", 1)));

        assertThatThrownBy(() -> service.save("proj_1", new VersionPreferenceRequest("COURSEWARE", "art_other")))
                .isInstanceOf(AppException.class)
                .hasMessage("This file belongs to another lesson.");
    }

    @Test
    void shouldRejectAFileThatDoesNotMatchTheVersionType() {
        when(projectService.requireWritableProject("proj_1")).thenReturn(new ProjectEntity());
        when(artifactRepository.findById("art_pages")).thenReturn(Optional.of(ready("art_pages", "proj_1", "INTERMEDIATE_FILE", 1)));

        assertThatThrownBy(() -> service.save("proj_1", new VersionPreferenceRequest("COURSEWARE", "art_pages")))
                .isInstanceOf(AppException.class)
                .hasMessage("This file cannot be the main version.");
    }

    private ArtifactEntity ready(String id, String projectId, String type, int versionNo) {
        ArtifactEntity entity = new ArtifactEntity();
        entity.setId(id);
        entity.setProjectId(projectId);
        entity.setArtifactType(type);
        entity.setStatus(ArtifactStatus.READY.name());
        entity.setVersionNo(versionNo);
        return entity;
    }

}
