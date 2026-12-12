package com.teachingagent.artifact.service;

import com.teachingagent.artifact.dto.ArtifactVO;
import com.teachingagent.artifact.dto.RevisionRequest;
import com.teachingagent.artifact.entity.ArtifactEntity;
import com.teachingagent.artifact.enums.ArtifactStatus;
import com.teachingagent.artifact.enums.ArtifactType;
import com.teachingagent.artifact.repository.ArtifactRepository;
import com.teachingagent.auth.security.CurrentUser;
import com.teachingagent.auth.security.CurrentUserContext;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.generation.entity.GenerationJobEntity;
import com.teachingagent.generation.entity.GenerationSourceEntity;
import com.teachingagent.generation.enums.GenerationJobStatus;
import com.teachingagent.generation.enums.GenerationJobType;
import com.teachingagent.generation.enums.GenerationOutputType;
import com.teachingagent.generation.enums.GenerationSourceType;
import com.teachingagent.generation.renderer.RenderedArtifact;
import com.teachingagent.generation.enums.GenerationSourceStatus;
import com.teachingagent.generation.repository.GenerationJobRepository;
import com.teachingagent.generation.repository.GenerationSourceRepository;
import com.teachingagent.generation.service.GenerationSourceStorageService;
import com.teachingagent.generation.service.StoredFile;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.project.service.ProjectService;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.Jsoup;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class ArtifactRevisionService {

    static final int MAX_TEXT_LENGTH = 100_000;

    private final ArtifactRepository artifactRepository;
    private final GenerationJobRepository generationJobRepository;
    private final ProjectService projectService;
    private final ArtifactStorageService artifactStorageService;
    private final TimeProvider timeProvider;
    private final ArtifactPreferenceService artifactPreferenceService;
    private final GenerationSourceRepository generationSourceRepository;
    private final GenerationSourceStorageService generationSourceStorageService;

    public ArtifactRevisionService(ArtifactRepository artifactRepository,
                                   GenerationJobRepository generationJobRepository,
                                   ProjectService projectService,
                                   ArtifactStorageService artifactStorageService,
                                   TimeProvider timeProvider,
                                   ArtifactPreferenceService artifactPreferenceService,
                                   GenerationSourceRepository generationSourceRepository,
                                   GenerationSourceStorageService generationSourceStorageService) {
        this.artifactRepository = artifactRepository;
        this.generationJobRepository = generationJobRepository;
        this.projectService = projectService;
        this.artifactStorageService = artifactStorageService;
        this.timeProvider = timeProvider;
        this.artifactPreferenceService = artifactPreferenceService;
        this.generationSourceRepository = generationSourceRepository;
        this.generationSourceStorageService = generationSourceStorageService;
    }

    /** A finished, not yet saved slides job for an edited deck; render with it, then {@link #saveDeckVersion}. */
    public GenerationJobEntity newDeckJob(String projectId, String title) {
        GenerationJobEntity job = newJob(projectId, EditedKind.SLIDES, timeProvider.now());
        if (title != null && !title.isBlank()) {
            job.setTitle(title);
        }
        return job;
    }

    /**
     * Saves an edited deck as a new slides version: the job, its COURSEWARE_DECK_JSON source (so the
     * version can be edited again) and the rendered PPTX + SVG pages. The PPTX becomes the main version.
     */
    @Transactional
    public List<ArtifactVO> saveDeckVersion(GenerationJobEntity job, byte[] deckJson, List<RenderedArtifact> rendered) {
        OffsetDateTime now = timeProvider.now();
        int versionNo = artifactRepository.nextVersionNo(job.getProjectId(), GenerationOutputType.COURSEWARE.name());
        job.setArtifactCount(rendered.size());
        job.setFinishedAt(now);
        job.setUpdatedAt(now);
        generationJobRepository.save(job);
        saveDeckSource(job, deckJson, now);
        List<ArtifactVO> saved = new ArrayList<>();
        for (RenderedArtifact item : rendered) {
            if (item != null && item.content() != null && item.content().length > 0) {
                saved.add(storeArtifact(job, item, versionNo, now));
            }
        }
        ArtifactVO primary = saved.stream()
                .filter(item -> ArtifactType.COURSEWARE_PPTX.name().equals(item.artifactType()))
                .findFirst()
                .orElse(saved.get(0));
        artifactPreferenceService.remember(job.getProjectId(), ArtifactPreferenceService.COURSEWARE, primary.id());
        return List.copyOf(saved);
    }

    private void saveDeckSource(GenerationJobEntity job, byte[] deckJson, OffsetDateTime now) {
        String sourceId = newId("gsrc_");
        String fileName = "courseware-deck.json";
        StoredFile stored = generationSourceStorageService.store(
                job.getProjectId(), job.getId(), sourceId, 1, fileName, deckJson, "application/json");
        GenerationSourceEntity source = new GenerationSourceEntity();
        source.setId(sourceId);
        source.setProjectId(job.getProjectId());
        source.setGenerationJobId(job.getId());
        source.setSourceType(GenerationSourceType.COURSEWARE_DECK_JSON.name());
        source.setFileName(fileName);
        source.setMimeType("application/json");
        source.setFileSize((long) deckJson.length);
        source.setVersionNo(1);
        source.setChecksum(stored.checksum());
        source.setStorageProvider(stored.storageProvider());
        source.setStorageKey(stored.storageKey());
        source.setStoragePath(stored.storagePath());
        source.setStatus(GenerationSourceStatus.PROCESSED.name());
        source.setNote("Edited slides");
        source.setCreatedBy(job.getCreatedBy());
        source.setCreatedAt(now);
        source.setUpdatedAt(now);
        generationSourceRepository.save(source);
    }

    @Transactional
    public List<ArtifactVO> revise(String projectId, RevisionRequest request) {
        projectService.requireReadableProject(projectId);
        String text = request == null || request.text() == null ? "" : request.text().trim();
        if (text.isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "The lesson text is empty.");
        }
        if (text.length() > MAX_TEXT_LENGTH) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "The lesson text is too long.");
        }
        ArtifactEntity source = artifactRepository.findById(request.sourceArtifactId())
                .orElseThrow(() -> new AppException(ErrorCode.ARTIFACT_NOT_FOUND));
        if (!projectId.equals(source.getProjectId())) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "This file belongs to another lesson.");
        }
        if (!ArtifactStatus.READY.name().equals(source.getStatus())) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "The export is not ready.");
        }

        EditedKind kind = editedKind(source.getArtifactType());
        String outputType = GenerationOutputType.COURSEWARE.name();
        int versionNo = artifactRepository.nextVersionNo(projectId, outputType);
        OffsetDateTime now = timeProvider.now();
        GenerationJobEntity job = newJob(projectId, kind, now);
        List<RenderedArtifact> rendered = List.of(renderSlides(source, text));
        job.setArtifactCount(rendered.size());
        generationJobRepository.save(job);

        List<ArtifactVO> saved = new ArrayList<>();
        for (RenderedArtifact item : rendered) {
            if (item == null || item.content() == null || item.content().length == 0) {
                continue;
            }
            saved.add(storeArtifact(job, item, versionNo, now));
        }
        if (saved.isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "The lesson text is empty.");
        }
        ArtifactVO primary = primarySaved(kind, saved);
        artifactPreferenceService.remember(projectId, familyOf(kind), primary.id());
        return List.copyOf(saved);
    }

    private ArtifactVO primarySaved(EditedKind kind, List<ArtifactVO> saved) {
        List<String> order = List.of("COURSEWARE_HTML");
        for (String type : order) {
            for (ArtifactVO item : saved) {
                if (type.equals(item.artifactType())) {
                    return item;
                }
            }
        }
        return saved.get(0);
    }

    private String familyOf(EditedKind kind) {
        return ArtifactPreferenceService.COURSEWARE;
    }

    private RenderedArtifact renderSlides(ArtifactEntity source, String text) {
        String html = sanitizeCoursewareHtml(text);
        String fileName = source.getFileName() == null || source.getFileName().isBlank()
                ? "edited-slides.html"
                : source.getFileName();
        return new RenderedArtifact(
                ArtifactType.COURSEWARE_HTML.name(),
                fileName,
                "text/html; charset=UTF-8",
                html.getBytes(StandardCharsets.UTF_8),
                true
        );
    }

    private String sanitizeCoursewareHtml(String html) {
        Document document = Jsoup.parse(html);
        document.select("script, iframe, object, embed").remove();
        for (Element element : document.getAllElements()) {
            List<String> eventAttributes = new ArrayList<>();
            for (Attribute attribute : element.attributes()) {
                String key = attribute.getKey();
                if (key != null && key.toLowerCase(Locale.ROOT).startsWith("on")) {
                    eventAttributes.add(key);
                }
            }
            eventAttributes.forEach(element::removeAttr);
            stripUnsafeUrl(element, "href");
            stripUnsafeUrl(element, "src");
        }
        if (document.body() == null || document.body().text().isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "The lesson text is empty.");
        }
        document.outputSettings().charset(StandardCharsets.UTF_8);
        return document.outerHtml();
    }

    private void stripUnsafeUrl(Element element, String attribute) {
        String value = element.attr(attribute);
        if (value != null && value.trim().toLowerCase(Locale.ROOT).startsWith("javascript:")) {
            element.removeAttr(attribute);
        }
    }

    private EditedKind editedKind(String artifactType) {
        if (ArtifactType.COURSEWARE_HTML.name().equals(artifactType)) {
            return EditedKind.SLIDES;
        }
        throw new AppException(ErrorCode.VALIDATION_ERROR, "This file cannot be edited.");
    }

    private GenerationJobEntity newJob(String projectId, EditedKind kind, OffsetDateTime now) {
        CurrentUser user = CurrentUserContext.get();
        GenerationJobEntity job = new GenerationJobEntity();
        job.setId(newId("gj_"));
        job.setProjectId(projectId);
        job.setJobType(GenerationJobType.SLIDE_DECK.name());
        job.setTitle("Edited slides");
        job.setOutputType(GenerationOutputType.COURSEWARE.name());
        job.setStatus(GenerationJobStatus.SUCCEEDED.name());
        job.setProgress(100);
        job.setArtifactCount(0);
        job.setResultSummary("Saved an edited version.");
        job.setCreatedBy(user == null ? null : user.id());
        job.setCreatedAt(now);
        job.setUpdatedAt(now);
        job.setStartedAt(now);
        job.setFinishedAt(now);
        return job;
    }

    private ArtifactVO storeArtifact(GenerationJobEntity job,
                                     RenderedArtifact rendered,
                                     int versionNo,
                                     OffsetDateTime now) {
        ArtifactEntity artifact = new ArtifactEntity();
        artifact.setId(newId("art_"));
        artifact.setProjectId(job.getProjectId());
        artifact.setGenerationJobId(job.getId());
        artifact.setArtifactType(rendered.artifactType());
        artifact.setFileName(rendered.fileName());
        artifact.setMimeType(rendered.mimeType());
        artifact.setFileSize((long) rendered.content().length);
        artifact.setVersionNo(versionNo);
        artifact.setPreviewSupported(rendered.previewSupported());
        artifact.setStatus(ArtifactStatus.READY.name());
        artifact.setCreatedAt(now);
        artifact.setUpdatedAt(now);
        StoredFile storedFile = artifactStorageService.store(
                job.getProjectId(),
                job.getId(),
                artifact.getId(),
                rendered.fileName(),
                rendered.content(),
                rendered.mimeType()
        );
        artifact.setStorageProvider(storedFile.storageProvider());
        artifact.setStorageKey(storedFile.storageKey());
        artifact.setStoragePath(storedFile.storagePath());
        artifact.setChecksum(storedFile.checksum());
        artifactRepository.save(artifact);
        return toVO(artifact);
    }

    private ArtifactVO toVO(ArtifactEntity entity) {
        return new ArtifactVO(
                entity.getId(),
                entity.getProjectId(),
                entity.getGenerationJobId(),
                entity.getArtifactType(),
                entity.getFileName(),
                entity.getMimeType(),
                entity.getFileSize(),
                entity.getVersionNo(),
                entity.getStorageProvider(),
                entity.getStorageKey(),
                entity.getStoragePath(),
                entity.getStatus(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getChecksum(),
                entity.getPreviewSupported()
        );
    }

    private static String newId(String prefix) {
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    private enum EditedKind {
        SLIDES
    }
}
