package com.teachingagent.moodle.service;

import com.teachingagent.artifact.entity.ArtifactEntity;
import com.teachingagent.artifact.entity.ArtifactPreferenceEntity;
import com.teachingagent.artifact.repository.ArtifactPreferenceRepository;
import com.teachingagent.artifact.repository.ArtifactRepository;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.course.SemesterCourseMapper;
import com.teachingagent.infra.adapter.ObjectStorageAdapter;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.moodle.client.MoodleClient;
import com.teachingagent.moodle.client.MoodleCourse;
import com.teachingagent.moodle.client.MoodleResource;
import com.teachingagent.moodle.client.UnconfiguredMoodleClient;
import com.teachingagent.moodle.entity.MoodlePublicationEntity;
import com.teachingagent.moodle.repository.MoodlePublicationRepository;
import com.teachingagent.project.entity.ProjectEntity;
import com.teachingagent.project.service.ProjectService;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MoodlePublishServiceTest {

    @Test
    void shouldPublishTheNewestSlides() {
        RecordingClient client = new RecordingClient(true);
        MoodlePublicationRepository publications = mock(MoodlePublicationRepository.class);
        ObjectStorageAdapter storage = mock(ObjectStorageAdapter.class);
        when(storage.readObject("slides-path")).thenReturn("slides".getBytes());
        MoodlePublishService service = service(client, publications, storage);

        ProjectEntity project = new ProjectEntity();
        project.setId("proj_demo");
        project.setName("Dijkstra shortest paths");

        service.publishSelected(project, List.of(
                artifact("COURSEWARE_HTML", "old-slides.html", "slides-path", 1),
                artifact("COURSEWARE_PPTX", "Dijkstra_slides.pptx", "slides-path", 3)
        ));

        assertThat(client.uploaded).containsExactly("Dijkstra_slides.pptx");
        assertThat(client.courseNames).containsExactly("Dijkstra shortest paths");
        verify(publications).save(any(MoodlePublicationEntity.class));
        MoodlePublicationEntity saved = client.saved;
        assertThat(saved.getMoodleCourseId()).isEqualTo(42L);
        assertThat(saved.getCourseUrl()).isEqualTo("https://moodle.example/course/view.php?id=42");
        assertThat(saved.getStatus()).isEqualTo("PUBLISHED");
        assertThat(saved.getFileNames()).isEqualTo("Dijkstra_slides.pptx");
        assertThat(client.published).containsExactly("1||Dijkstra_slides.pptx|ta-proj_demo");
        assertThat(client.courseKeys).containsExactly("proj_demo");
    }

    @Test
    void shouldPublishACourseWeekIntoItsSectionOfOneSemesterCourse() {
        RecordingClient client = new RecordingClient(true);
        ObjectStorageAdapter storage = mock(ObjectStorageAdapter.class);
        when(storage.readObject(any())).thenReturn("bytes".getBytes());
        SemesterCourseMapper courses = mock(SemesterCourseMapper.class);
        when(courses.findByProject("proj_week9")).thenReturn(
                new SemesterCourseMapper.Week("course_cs210", 9, "Hash tables", "{}", 1, "proj_week9"));
        when(courses.find("course_cs210")).thenReturn(new SemesterCourseMapper.Course("course_cs210", "usr_1",
                "CS210 Data Structures and Algorithms", "Autumn 2026", null, null, null, "OUTLINED", null, null,
                null, null));
        when(courses.weeks("course_cs210")).thenReturn(List.of(
                new SemesterCourseMapper.Week("course_cs210", 1, "Big-O", "{}", 1, null),
                new SemesterCourseMapper.Week("course_cs210", 9, "Hash tables", "{}", 1, "proj_week9")));
        MoodlePublishService service = service(client, mock(MoodlePublicationRepository.class), storage, courses);
        ProjectEntity project = new ProjectEntity();
        project.setId("proj_week9");
        project.setName("CS210 Data Structures and Algorithms · Autumn 2026 · Week 9");

        service.publishSelected(project, List.of(artifact("COURSEWARE_PPTX", "Hash_Tables_slides.pptx", "p", 1)));

        assertThat(client.courseKeys).containsExactly("ta-course-course_cs210");
        assertThat(client.courseNames).containsExactly("CS210 Data Structures and Algorithms · Autumn 2026");
        assertThat(client.published).containsExactly(
                "9|Week 9 · Hash tables|Week 9 · Hash tables · Slides|ta-proj_week9");
        assertThat(client.uploaded).containsExactly("Hash_Tables_slides.pptx");
        assertThat(client.named).containsExactly("42|{1=Week 1 · Big-O, 9=Week 9 · Hash tables}");
    }

    @Test
    void shouldStillPublishWhenTheSiteCannotNameSections() {
        RecordingClient client = new RecordingClient(true);
        client.namingFails = true;
        ObjectStorageAdapter storage = mock(ObjectStorageAdapter.class);
        when(storage.readObject(any())).thenReturn("bytes".getBytes());
        SemesterCourseMapper courses = mock(SemesterCourseMapper.class);
        when(courses.findByProject("proj_week9")).thenReturn(
                new SemesterCourseMapper.Week("course_cs210", 9, "Hash tables", "{}", 1, "proj_week9"));
        when(courses.find("course_cs210")).thenReturn(new SemesterCourseMapper.Course("course_cs210", "usr_1",
                "CS210", "Autumn 2026", null, null, null, "OUTLINED", null, null, null, null));
        when(courses.weeks("course_cs210")).thenReturn(List.of(
                new SemesterCourseMapper.Week("course_cs210", 9, "Hash tables", "{}", 1, "proj_week9")));
        MoodlePublishService service = service(client, mock(MoodlePublicationRepository.class), storage, courses);
        ProjectEntity project = new ProjectEntity();
        project.setId("proj_week9");

        var result = service.publishSelected(project, List.of(artifact("COURSEWARE_PPTX", "Hash_Tables_slides.pptx", "p", 1)));

        assertThat(result.status()).isEqualTo("PUBLISHED");
        assertThat(client.published).hasSize(1);
    }

    @Test
    void shouldPublishTheChosenSlidesVersion() {
        RecordingClient client = new RecordingClient(true);
        MoodlePublicationRepository publications = mock(MoodlePublicationRepository.class);
        ObjectStorageAdapter storage = mock(ObjectStorageAdapter.class);
        when(storage.readObject(any())).thenReturn("bytes".getBytes());
        MoodlePublishService service = service(client, publications, storage);
        ProjectEntity project = new ProjectEntity();
        project.setId("proj_demo");
        project.setName("Dijkstra shortest paths");

        ArtifactPreferenceEntity slidesPreference = new ArtifactPreferenceEntity();
        slidesPreference.setFamily("COURSEWARE");
        slidesPreference.setArtifactId("art_old_slides");

        service.publishSelected(project, List.of(
                artifact("art_old_slides", "COURSEWARE_PPTX", "old-slides.pptx", "old-slides", 2),
                artifact("art_new_slides", "COURSEWARE_PPTX", "new-slides.pptx", "new-slides", 4)
        ), List.of(slidesPreference));

        assertThat(client.uploaded).containsExactly("old-slides.pptx");
    }

    @Test
    void shouldRejectALessonWithNoExportsBeforeCallingMoodle() {
        RecordingClient client = new RecordingClient(true);
        MoodlePublishService service = service(client, mock(MoodlePublicationRepository.class), mock(ObjectStorageAdapter.class));
        ProjectEntity project = new ProjectEntity();
        project.setId("proj_empty");
        project.setName("Empty");

        assertThatThrownBy(() -> service.publishSelected(project, List.of()))
                .isInstanceOf(AppException.class)
                .hasMessage(MoodlePublishService.GENERATE_FIRST);
        assertThat(client.uploaded).isEmpty();
        assertThat(client.courseNames).isEmpty();
    }

    @Test
    void shouldStayOfflineWhenMoodleIsNotConfigured() {
        RecordingClient client = new RecordingClient(false);
        MoodlePublishService service = service(client, mock(MoodlePublicationRepository.class), mock(ObjectStorageAdapter.class));
        ProjectEntity project = new ProjectEntity();
        project.setId("proj_offline");
        project.setName("Offline");

        assertThatThrownBy(() -> service.publishSelected(project, List.of(
                artifact("COURSEWARE_PPTX", "slides.pptx", "slides-path", 1)
        )))
                .isInstanceOf(AppException.class)
                .hasMessage(UnconfiguredMoodleClient.MESSAGE);
        assertThat(client.uploaded).isEmpty();
        assertThat(client.courseNames).isEmpty();
    }

    private MoodlePublishService service(MoodleClient client,
                                         MoodlePublicationRepository publications,
                                         ObjectStorageAdapter storage) {
        return service(client, publications, storage, mock(SemesterCourseMapper.class));
    }

    private MoodlePublishService service(MoodleClient client,
                                         MoodlePublicationRepository publications,
                                         ObjectStorageAdapter storage,
                                         SemesterCourseMapper courses) {
        RecordingClient recording = client instanceof RecordingClient recordingClient ? recordingClient : null;
        if (recording != null) {
            org.mockito.Mockito.doAnswer(invocation -> {
                recording.saved = invocation.getArgument(0);
                return null;
            }).when(publications).save(any(MoodlePublicationEntity.class));
        }
        TimeProvider timeProvider = mock(TimeProvider.class);
        when(timeProvider.now()).thenReturn(OffsetDateTime.of(2026, 10, 25, 4, 0, 0, 0, ZoneOffset.UTC));
        return new MoodlePublishService(
                mock(ProjectService.class),
                mock(ArtifactRepository.class),
                storage,
                client,
                publications,
                mock(ArtifactPreferenceRepository.class),
                timeProvider,
                courses
        );
    }

    private ArtifactEntity artifact(String type, String fileName, String path, int version) {
        return artifact("art_" + type + "_" + version, type, fileName, path, version);
    }

    private ArtifactEntity artifact(String id, String type, String fileName, String path, int version) {
        ArtifactEntity entity = new ArtifactEntity();
        entity.setId(id);
        entity.setArtifactType(type);
        entity.setFileName(fileName);
        entity.setStoragePath(path);
        entity.setStatus("READY");
        entity.setVersionNo(version);
        entity.setCreatedAt(OffsetDateTime.of(2026, 10, 25, 3, version, 0, 0, ZoneOffset.UTC));
        return entity;
    }

    private static final class RecordingClient implements MoodleClient {
        private final boolean configured;
        private final List<String> uploaded = new ArrayList<>();
        private final List<String> courseNames = new ArrayList<>();
        private final List<String> courseKeys = new ArrayList<>();
        private final List<String> published = new ArrayList<>();
        private final List<String> named = new ArrayList<>();
        private boolean namingFails;
        private MoodlePublicationEntity saved;

        private RecordingClient(boolean configured) {
            this.configured = configured;
        }

        @Override
        public boolean configured() {
            return configured;
        }

        @Override
        public MoodleCourse ensureCourse(String idNumber, String fullName) {
            if (!configured) {
                throw new AssertionError("socket");
            }
            courseNames.add(fullName);
            courseKeys.add(idNumber);
            return new MoodleCourse(42, "https://moodle.example/course/view.php?id=42");
        }

        @Override
        public int uploadDraft(String fileName, byte[] content) {
            if (!configured) {
                throw new AssertionError("socket");
            }
            uploaded.add(fileName);
            return 100 + uploaded.size();
        }

        @Override
        public MoodleResource publishFile(long courseId, int section, String sectionName, String name, String key,
                                          int draftItemId) {
            if (!configured) {
                throw new AssertionError("socket");
            }
            published.add(section + "|" + sectionName + "|" + name + "|" + key);
            return new MoodleResource(7, name, false);
        }

        @Override
        public void nameSections(long courseId, java.util.SortedMap<Integer, String> names) {
            if (namingFails) {
                throw new IllegalStateException("Can't find data record in database table external_functions.");
            }
            named.add(courseId + "|" + names);
        }
    }
}
