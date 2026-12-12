package com.teachingagent.artifact.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.teachingagent.artifact.dto.ArtifactVO;
import com.teachingagent.artifact.dto.DeckCandidatesVO;
import com.teachingagent.artifact.dto.DeckDraftVO;
import com.teachingagent.artifact.dto.DeckRevisionRequest;
import com.teachingagent.artifact.dto.DeckRevisionVO;
import com.teachingagent.artifact.entity.ArtifactEntity;
import com.teachingagent.artifact.entity.DeckDraftEntity;
import com.teachingagent.artifact.enums.ArtifactType;
import com.teachingagent.artifact.repository.ArtifactRepository;
import com.teachingagent.artifact.repository.DeckDraftRepository;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.generation.entity.GenerationJobEntity;
import com.teachingagent.generation.renderer.RenderedArtifact;
import com.teachingagent.infra.adapter.ObjectStorageAdapter;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.project.entity.ProjectEntity;
import com.teachingagent.project.service.ProjectService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Slide edits kept as an unsaved draft of the lesson's slides. Each change is rendered and stored
 * as a snapshot, so the preview updates at once and Undo / Redo move between snapshots without
 * re-rendering. Undone snapshots stay until a new change replaces them. Nothing reaches the
 * version list until the teacher saves the draft.
 */
@Service
public class DeckDraftService {

    private static final Logger log = LoggerFactory.getLogger(DeckDraftService.class);

    /** Undo history kept per draft; older steps can no longer be undone but stay in the count. */
    static final int MAX_STEPS = 30;

    private final DeckDraftRepository deckDraftRepository;
    private final DeckRevisionService deckRevisionService;
    private final ArtifactRevisionService artifactRevisionService;
    private final ArtifactRepository artifactRepository;
    private final ProjectService projectService;
    private final ObjectStorageAdapter objectStorageAdapter;
    private final TimeProvider timeProvider;
    private final ObjectMapper objectMapper;

    public DeckDraftService(DeckDraftRepository deckDraftRepository,
                            DeckRevisionService deckRevisionService,
                            ArtifactRevisionService artifactRevisionService,
                            ArtifactRepository artifactRepository,
                            ProjectService projectService,
                            ObjectStorageAdapter objectStorageAdapter,
                            TimeProvider timeProvider,
                            ObjectMapper objectMapper) {
        this.deckDraftRepository = deckDraftRepository;
        this.deckRevisionService = deckRevisionService;
        this.artifactRevisionService = artifactRevisionService;
        this.artifactRepository = artifactRepository;
        this.projectService = projectService;
        this.objectStorageAdapter = objectStorageAdapter;
        this.timeProvider = timeProvider;
        this.objectMapper = objectMapper;
    }

    record StepFile(String artifactType, String fileName, String mimeType, boolean previewSupported,
                    String renderSummary, String storagePath) {
    }

    record Step(String label, String deckPath, List<StepFile> files) {
    }

    /** The lesson's draft (possibly with only redo steps left), or null when there is none. */
    public DeckDraftVO get(String projectId) {
        projectService.requireReadableProject(projectId);
        return deckDraftRepository.find(projectId).map(draft -> toVO(draft, readSteps(draft), List.of())).orElse(null);
    }

    public DeckDraftVO apply(String projectId, DeckRevisionRequest request) {
        ProjectEntity project = projectService.requireWritableProject(projectId);
        DeckDraftEntity draft = deckDraftRepository.find(projectId).orElse(null);
        if (draft != null && draft.getChangeCount() == 0 && !sameVersion(draft, request.baseArtifactId())) {
            // only undone steps are left on another version: nothing to lose, start over here
            discard(projectId);
            draft = null;
        }
        List<Step> steps;
        if (draft == null) {
            steps = new ArrayList<>();
            OffsetDateTime now = timeProvider.now();
            draft = new DeckDraftEntity();
            draft.setProjectId(projectId);
            draft.setBaseArtifactId(request.baseArtifactId());
            draft.setChangeCount(0);
            draft.setUndoneCount(0);
            draft.setCreatedAt(now);
        } else {
            if (!sameVersion(draft, request.baseArtifactId())) {
                throw new AppException(ErrorCode.STATUS_CONFLICT,
                        "You have unsaved changes on another slides version. Save or discard them first.");
            }
            steps = readSteps(draft);
        }
        int applied = steps.size() - draft.getUndoneCount();
        ObjectNode deck = applied == 0
                ? deckRevisionService.baseDeck(projectId, draft.getBaseArtifactId())
                : (ObjectNode) readJson(steps.get(applied - 1).deckPath()).deepCopy();

        List<String> warnings = new ArrayList<>();
        deckRevisionService.applyChange(project, deck, request, warnings);
        byte[] deckJson = deckRevisionService.toBytes(deck);
        GenerationJobEntity job = artifactRevisionService.newDeckJob(projectId, deck.path("deckTitle").asText(""));
        List<RenderedArtifact> rendered = deckRevisionService.render(job, deckJson);

        // a new change replaces whatever could have been redone
        while (steps.size() > applied) {
            deleteFiles(steps.remove(steps.size() - 1));
        }
        steps.add(storeStep(projectId, DeckRevisionService.describe(request), deckJson, rendered));
        while (steps.size() > MAX_STEPS) {
            deleteFiles(steps.remove(0));
        }
        draft.setUndoneCount(0);
        draft.setChangeCount(draft.getChangeCount() + 1);
        return store(draft, steps, warnings);
    }

    /**
     * Versions of one slide for an Ask AI request, written against the draft when it belongs to the same
     * slides version, else against that version. The draft is not changed; the teacher's choice is applied
     * afterwards as a "choose" change.
     */
    public DeckCandidatesVO candidates(String projectId, DeckRevisionRequest request) {
        ProjectEntity project = projectService.requireWritableProject(projectId);
        DeckDraftEntity draft = deckDraftRepository.find(projectId).orElse(null);
        ObjectNode deck = deckRevisionService.baseDeck(projectId, request.baseArtifactId());
        if (draft != null && sameVersion(draft, request.baseArtifactId())) {
            List<Step> steps = readSteps(draft);
            int applied = steps.size() - draft.getUndoneCount();
            if (applied > 0) {
                deck = (ObjectNode) readJson(steps.get(applied - 1).deckPath()).deepCopy();
            }
        }
        return deckRevisionService.candidates(project, deck, request);
    }

    /** Takes back the last change; it stays available to redo. */
    public DeckDraftVO undo(String projectId) {
        projectService.requireWritableProject(projectId);
        DeckDraftEntity draft = requireDraft(projectId);
        List<Step> steps = readSteps(draft);
        if (!canUndo(draft, steps)) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "There is nothing more to undo.");
        }
        draft.setUndoneCount(draft.getUndoneCount() + 1);
        draft.setChangeCount(draft.getChangeCount() - 1);
        return store(draft, steps, List.of());
    }

    /** Applies again the change undone last. */
    public DeckDraftVO redo(String projectId) {
        projectService.requireWritableProject(projectId);
        DeckDraftEntity draft = requireDraft(projectId);
        List<Step> steps = readSteps(draft);
        if (draft.getUndoneCount() == 0) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "There is nothing to redo.");
        }
        draft.setUndoneCount(draft.getUndoneCount() - 1);
        draft.setChangeCount(draft.getChangeCount() + 1);
        return store(draft, steps, List.of());
    }

    /** Saves the draft as a new slides version (the main version) and clears it. */
    public DeckRevisionVO save(String projectId) {
        projectService.requireWritableProject(projectId);
        DeckDraftEntity draft = requireDraft(projectId);
        if (draft.getChangeCount() == 0) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "There are no unsaved slide changes.");
        }
        List<Step> steps = readSteps(draft);
        Step step = current(draft, steps);
        byte[] deckJson = objectStorageAdapter.readObject(step.deckPath());
        JsonNode deck = readJson(step.deckPath());
        List<RenderedArtifact> rendered = step.files().stream()
                .map(file -> new RenderedArtifact(file.artifactType(), file.fileName(), file.mimeType(),
                        objectStorageAdapter.readObject(file.storagePath()), file.previewSupported(), file.renderSummary()))
                .toList();
        GenerationJobEntity job = artifactRevisionService.newDeckJob(projectId, deck.path("deckTitle").asText(""));
        List<ArtifactVO> saved = artifactRevisionService.saveDeckVersion(job, deckJson, rendered);
        deckDraftRepository.delete(projectId);
        // the saved version has its own copies of the files
        steps.forEach(this::deleteFiles);
        return new DeckRevisionVO(saved, deck.path("slides").size(), List.of());
    }

    public void discard(String projectId) {
        projectService.requireWritableProject(projectId);
        deckDraftRepository.find(projectId).ifPresent(draft -> {
            List<Step> steps = readSteps(draft);
            deckDraftRepository.delete(projectId);
            steps.forEach(this::deleteFiles);
        });
    }

    private DeckDraftVO store(DeckDraftEntity draft, List<Step> steps, List<String> warnings) {
        draft.setSteps(writeSteps(steps));
        draft.setUpdatedAt(timeProvider.now());
        deckDraftRepository.save(draft);
        return toVO(draft, steps, warnings);
    }

    /** Draft files nobody needs any more; a failed delete only leaves a stray file, so it is logged, not raised. */
    private void deleteFiles(Step step) {
        List<String> paths = new ArrayList<>();
        paths.add(step.deckPath());
        step.files().forEach(file -> paths.add(file.storagePath()));
        for (String path : paths) {
            try {
                objectStorageAdapter.delete(path);
            } catch (RuntimeException ex) {
                log.warn("deck draft: could not delete {}: {}", path, ex.getMessage());
            }
        }
    }

    /** A draft belongs to one slides version; the PPTX and the SVG pages of that version both count. */
    private boolean sameVersion(DeckDraftEntity draft, String baseArtifactId) {
        if (Objects.equals(draft.getBaseArtifactId(), baseArtifactId)) {
            return true;
        }
        String draftJob = artifactRepository.findById(draft.getBaseArtifactId())
                .map(ArtifactEntity::getGenerationJobId).orElse(null);
        String requestJob = baseArtifactId == null ? null : artifactRepository.findById(baseArtifactId)
                .map(ArtifactEntity::getGenerationJobId).orElse(null);
        return draftJob != null && draftJob.equals(requestJob);
    }

    private static int applied(DeckDraftEntity draft, List<Step> steps) {
        return steps.size() - draft.getUndoneCount();
    }

    private static boolean canUndo(DeckDraftEntity draft, List<Step> steps) {
        int applied = applied(draft, steps);
        // once old steps were dropped, the earliest kept step can no longer be taken back
        return applied > 1 || (applied == 1 && draft.getChangeCount() <= 1);
    }

    private static Step current(DeckDraftEntity draft, List<Step> steps) {
        return steps.get(applied(draft, steps) - 1);
    }

    /** With every change undone, deck and pages are null: the version itself is what to show. */
    private DeckDraftVO toVO(DeckDraftEntity draft, List<Step> steps, List<String> warnings) {
        int applied = applied(draft, steps);
        Step step = applied > 0 ? steps.get(applied - 1) : null;
        String nextRedo = draft.getUndoneCount() > 0 ? steps.get(applied).label() : null;
        JsonNode pages = step == null ? null : step.files().stream()
                .filter(file -> ArtifactType.COURSEWARE_SVG_PAGES.name().equals(file.artifactType()))
                .findFirst()
                .map(file -> readJson(file.storagePath()))
                .orElse(null);
        return new DeckDraftVO(draft.getBaseArtifactId(), draft.getChangeCount(), canUndo(draft, steps),
                draft.getUndoneCount() > 0, step == null ? null : step.label(), nextRedo,
                step == null ? null : readJson(step.deckPath()), pages, List.copyOf(warnings), draft.getUpdatedAt());
    }

    private Step storeStep(String projectId, String label, byte[] deckJson, List<RenderedArtifact> rendered) {
        String prefix = "projects/" + projectId + "/deck-drafts/" + UUID.randomUUID().toString().replace("-", "") + "/";
        String deckPath = objectStorageAdapter.upload(prefix + "courseware-deck.json", deckJson, "application/json")
                .storagePath();
        List<StepFile> files = new ArrayList<>();
        for (RenderedArtifact item : rendered) {
            if (item == null || item.content() == null || item.content().length == 0) {
                continue;
            }
            String path = objectStorageAdapter.upload(prefix + safeName(item.fileName()), item.content(), item.mimeType())
                    .storagePath();
            files.add(new StepFile(item.artifactType(), item.fileName(), item.mimeType(), item.previewSupported(),
                    item.renderSummary(), path));
        }
        return new Step(label, deckPath, files);
    }

    private DeckDraftEntity requireDraft(String projectId) {
        return deckDraftRepository.find(projectId)
                .orElseThrow(() -> new AppException(ErrorCode.STATUS_CONFLICT, "There are no unsaved slide changes."));
    }

    private static String safeName(String fileName) {
        return fileName == null || fileName.isBlank() ? "file" : fileName.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private List<Step> readSteps(DeckDraftEntity draft) {
        try {
            List<Step> steps = objectMapper.readValue(draft.getSteps(), new TypeReference<List<Step>>() { });
            if (steps.isEmpty()) {
                throw new AppException(ErrorCode.STATUS_CONFLICT, "The unsaved slide changes cannot be read.");
            }
            return new ArrayList<>(steps);
        } catch (IOException ex) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "The unsaved slide changes cannot be read.");
        }
    }

    private String writeSteps(List<Step> steps) {
        try {
            return objectMapper.writeValueAsString(steps);
        } catch (IOException ex) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "Could not keep the slide changes.");
        }
    }

    private JsonNode readJson(String storagePath) {
        try {
            return objectMapper.readTree(objectStorageAdapter.readObject(storagePath));
        } catch (IOException ex) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "The unsaved slide changes cannot be read.");
        }
    }
}
