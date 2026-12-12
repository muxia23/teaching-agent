package com.teachingagent.moodle.service;

import com.teachingagent.artifact.entity.ArtifactEntity;
import com.teachingagent.artifact.entity.ArtifactPreferenceEntity;
import com.teachingagent.artifact.repository.ArtifactPreferenceRepository;
import com.teachingagent.artifact.repository.ArtifactRepository;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.course.SemesterCourseMapper;
import com.teachingagent.infra.adapter.ObjectStorageAdapter;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.moodle.client.MoodleClient;
import com.teachingagent.moodle.client.MoodleCourse;
import com.teachingagent.moodle.client.UnconfiguredMoodleClient;
import com.teachingagent.moodle.dto.MoodlePublicationVO;
import com.teachingagent.moodle.entity.MoodlePublicationEntity;
import com.teachingagent.moodle.repository.MoodlePublicationRepository;
import com.teachingagent.project.entity.ProjectEntity;
import com.teachingagent.project.service.ProjectService;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class MoodlePublishService {

    static final String NOT_CONNECTED = UnconfiguredMoodleClient.MESSAGE;
    static final String GENERATE_FIRST = "Generate slides before publishing.";

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(MoodlePublishService.class);
    private static final List<String> SLIDES_TYPES = List.of("COURSEWARE_PPTX", "PPTX", "COURSEWARE_HTML");

    private final ProjectService projectService;
    private final ArtifactRepository artifactRepository;
    private final ObjectStorageAdapter objectStorageAdapter;
    private final MoodleClient moodleClient;
    private final MoodlePublicationRepository publicationRepository;
    private final ArtifactPreferenceRepository preferenceRepository;
    private final TimeProvider timeProvider;
    private final SemesterCourseMapper courses;

    public MoodlePublishService(ProjectService projectService,
                                ArtifactRepository artifactRepository,
                                ObjectStorageAdapter objectStorageAdapter,
                                MoodleClient moodleClient,
                                MoodlePublicationRepository publicationRepository,
                                ArtifactPreferenceRepository preferenceRepository,
                                TimeProvider timeProvider,
                                SemesterCourseMapper courses) {
        this.projectService = projectService;
        this.artifactRepository = artifactRepository;
        this.objectStorageAdapter = objectStorageAdapter;
        this.moodleClient = moodleClient;
        this.publicationRepository = publicationRepository;
        this.preferenceRepository = preferenceRepository;
        this.timeProvider = timeProvider;
        this.courses = courses;
    }

    /**
     * Where a lesson goes in Moodle. A week of a semester course goes into that week's section of one Moodle
     * course for the whole semester; a lesson outside a course gets a Moodle course of its own.
     */
    record Target(String courseKey, String courseName, int section, String sectionName, String fileTitle,
                  java.util.SortedMap<Integer, String> sectionNames) {}

    Target target(ProjectEntity project, String fileName) {
        SemesterCourseMapper.Week week = courses.findByProject(project.getId());
        SemesterCourseMapper.Course course = week == null ? null : courses.find(week.courseId());
        if (course == null) {
            return new Target(project.getId(), project.getName(), 1, "", fileName, new java.util.TreeMap<>());
        }
        String section = sectionName(week);
        String courseName = course.name() + (blank(course.semester()) ? "" : " · " + course.semester().trim());
        // every week of the semester, so earlier weeks are named before their slides are published
        java.util.SortedMap<Integer, String> names = new java.util.TreeMap<>();
        for (SemesterCourseMapper.Week each : courses.weeks(course.id())) {
            names.put(each.weekNo(), sectionName(each));
        }
        return new Target("ta-course-" + course.id(), courseName, week.weekNo(), section, section + " · Slides", names);
    }

    private static String sectionName(SemesterCourseMapper.Week week) {
        return "Week " + week.weekNo() + (blank(week.topic()) ? "" : " · " + week.topic().trim());
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    public MoodlePublicationVO latest(String projectId) {
        ProjectEntity project = projectService.requireReadableProject(projectId);
        return publicationRepository.findLatest(project.getId())
                .map(this::toVo)
                .orElseGet(() -> empty(project.getId()));
    }

    public MoodlePublicationVO publish(String projectId) {
        ProjectEntity project = projectService.requireWritableProject(projectId);
        return publishSelected(
                project,
                artifactRepository.listPublishable(project.getId()),
                preferenceRepository.listByProject(project.getId())
        );
    }

    MoodlePublicationVO publishSelected(ProjectEntity project, List<ArtifactEntity> artifacts) {
        return publishSelected(project, artifacts, List.of());
    }

    MoodlePublicationVO publishSelected(ProjectEntity project,
                                        List<ArtifactEntity> artifacts,
                                        List<ArtifactPreferenceEntity> preferences) {
        if (!moodleClient.configured()) {
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, NOT_CONNECTED);
        }
        List<ArtifactEntity> selected = new ArrayList<>();
        pick(artifacts, SLIDES_TYPES, preferredId(preferences, "COURSEWARE")).ifPresent(selected::add);
        if (selected.isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, GENERATE_FIRST);
        }

        Long courseId = null;
        String courseUrl = null;
        List<String> names = new ArrayList<>();
        try {
            ArtifactEntity slides = selected.get(0);
            String fileName = cleanFileName(slides.getFileName());
            Target target = target(project, fileName);
            MoodleCourse course = moodleClient.ensureCourse(target.courseKey(), target.courseName());
            courseId = course.id();
            courseUrl = course.url();
            byte[] content = readContent(slides);
            int draftItemId = moodleClient.uploadDraft(fileName, content);
            moodleClient.publishFile(course.id(), target.section(), target.sectionName(), target.fileTitle(),
                    "ta-" + project.getId(), draftItemId);
            nameSections(course.id(), target.sectionNames());
            names.add(fileName);
            MoodlePublicationEntity saved = save(project.getId(), courseId, courseUrl, "PUBLISHED", String.join(", ", names), null);
            return toVo(saved);
        } catch (AppException ex) {
            save(project.getId(), courseId, courseUrl, "FAILED", names.isEmpty() ? null : String.join(", ", names), ex.getMessage());
            throw ex;
        } catch (RuntimeException ex) {
            save(project.getId(), courseId, courseUrl, "FAILED", names.isEmpty() ? null : String.join(", ", names), "Moodle did not accept the publication.");
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "Moodle did not accept the publication.");
        }
    }

    /** Names the course's week sections. A site still on plugin 1.1 lacks this call; the file is published anyway. */
    private void nameSections(long courseId, java.util.SortedMap<Integer, String> sectionNames) {
        if (sectionNames.isEmpty()) {
            return;
        }
        try {
            moodleClient.nameSections(courseId, sectionNames);
        } catch (RuntimeException ex) {
            log.warn("Moodle course {} sections were not named: {}", courseId, ex.getMessage());
        }
    }

    private byte[] readContent(ArtifactEntity artifact) {
        if (artifact.getStoragePath() == null || artifact.getStoragePath().isBlank()) {
            throw new AppException(ErrorCode.ARTIFACT_NOT_FOUND, "The export file is missing.");
        }
        byte[] content = objectStorageAdapter.readObject(artifact.getStoragePath());
        if (content == null || content.length == 0) {
            throw new AppException(ErrorCode.ARTIFACT_NOT_FOUND, "The export file is empty.");
        }
        return content;
    }

    private String preferredId(List<ArtifactPreferenceEntity> preferences, String family) {
        if (preferences == null) {
            return null;
        }
        for (ArtifactPreferenceEntity preference : preferences) {
            if (family.equals(preference.getFamily()) && preference.getArtifactId() != null && !preference.getArtifactId().isBlank()) {
                return preference.getArtifactId();
            }
        }
        return null;
    }

    private Optional<ArtifactEntity> pick(List<ArtifactEntity> artifacts, List<String> types, String preferredArtifactId) {
        if (preferredArtifactId != null && artifacts != null) {
            Optional<ArtifactEntity> preferred = artifacts.stream()
                    .filter(artifact -> preferredArtifactId.equals(artifact.getId()))
                    .filter(artifact -> "READY".equals(artifact.getStatus()))
                    .findFirst();
            if (preferred.isPresent() && preferred.get().getVersionNo() != null) {
                Integer versionNo = preferred.get().getVersionNo();
                List<ArtifactEntity> group = artifacts.stream()
                        .filter(artifact -> versionNo.equals(artifact.getVersionNo()))
                        .toList();
                Optional<ArtifactEntity> chosen = pickNewest(group, types);
                if (chosen.isPresent()) {
                    return chosen;
                }
            }
        }
        return pickNewest(artifacts, types);
    }

    private Optional<ArtifactEntity> pickNewest(List<ArtifactEntity> artifacts, List<String> types) {
        if (artifacts == null || artifacts.isEmpty()) {
            return Optional.empty();
        }
        for (String type : types) {
            Optional<ArtifactEntity> found = artifacts.stream()
                    .filter(artifact -> type.equals(artifact.getArtifactType()))
                    .filter(artifact -> "READY".equals(artifact.getStatus()))
                    .max(Comparator
                            .comparing(ArtifactEntity::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder()))
                            .thenComparing(ArtifactEntity::getVersionNo, Comparator.nullsLast(Comparator.naturalOrder())));
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    private String cleanFileName(String name) {
        String value = name == null ? "" : name.replace('\\', '/');
        int slash = value.lastIndexOf('/');
        if (slash >= 0) {
            value = value.substring(slash + 1);
        }
        value = value.replaceAll("[\\r\\n\\t]", " ").trim();
        if (value.isBlank()) {
            return "lesson-file";
        }
        if (value.length() > 180) {
            return value.substring(0, 180);
        }
        return value;
    }

    private MoodlePublicationEntity save(String projectId, Long courseId, String courseUrl, String status,
                                         String fileNames, String errorMessage) {
        MoodlePublicationEntity entity = new MoodlePublicationEntity();
        entity.setId("mpub_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        entity.setProjectId(projectId);
        entity.setMoodleCourseId(courseId);
        entity.setCourseUrl(truncate(courseUrl, 512));
        entity.setStatus(status);
        entity.setFileNames(truncate(fileNames, 1024));
        entity.setErrorMessage(truncate(errorMessage, 1024));
        entity.setCreatedAt(timeProvider.now());
        publicationRepository.save(entity);
        return entity;
    }

    private String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }

    private MoodlePublicationVO empty(String projectId) {
        return new MoodlePublicationVO(null, projectId, null, null, "NONE", null, null, null);
    }

    private MoodlePublicationVO toVo(MoodlePublicationEntity entity) {
        return new MoodlePublicationVO(
                entity.getId(),
                entity.getProjectId(),
                entity.getMoodleCourseId(),
                entity.getCourseUrl(),
                entity.getStatus(),
                entity.getFileNames(),
                entity.getErrorMessage(),
                entity.getCreatedAt()
        );
    }
}
