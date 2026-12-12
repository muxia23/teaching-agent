package com.teachingagent.artifact.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.teachingagent.ai.dto.AiCoursewareGenerateRequest;
import com.teachingagent.ai.dto.AiGenerationSummary;
import com.teachingagent.ai.dto.AiProjectSummary;
import com.teachingagent.ai.patch.SlidePatchWriter;
import com.teachingagent.ai.ranking.EditCandidateRanker;
import com.teachingagent.ai.service.AiRequestAssembler;
import com.teachingagent.ai.service.SlideDeckGenerationService;
import com.teachingagent.artifact.dto.ArtifactVO;
import com.teachingagent.artifact.dto.DeckCandidatesVO;
import com.teachingagent.artifact.dto.DeckRevisionRequest;
import com.teachingagent.artifact.dto.DeckRevisionVO;
import com.teachingagent.artifact.entity.ArtifactEntity;
import com.teachingagent.artifact.enums.ArtifactStatus;
import com.teachingagent.artifact.enums.ArtifactType;
import com.teachingagent.artifact.repository.ArtifactRepository;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.generation.entity.GenerationJobEntity;
import com.teachingagent.generation.entity.GenerationSourceEntity;
import com.teachingagent.generation.enums.GenerationOutputType;
import com.teachingagent.generation.enums.GenerationSourceType;
import com.teachingagent.generation.pipeline.quality.SlideOutlineInspector;
import com.teachingagent.generation.renderer.CoursewareRenderer;
import com.teachingagent.generation.renderer.GenerationRenderRequest;
import com.teachingagent.generation.renderer.RenderedArtifact;
import com.teachingagent.generation.renderer.pptmaster.PptMasterClient;
import com.teachingagent.generation.repository.GenerationJobRepository;
import com.teachingagent.generation.repository.GenerationSourceRepository;
import com.teachingagent.generation.service.GenerationInputAssembler;
import com.teachingagent.generation.service.GenerationSourceSelectionResolver;
import com.teachingagent.infra.adapter.ObjectStorageAdapter;
import com.teachingagent.preference.PreferenceService;
import com.teachingagent.project.entity.ProjectEntity;
import com.teachingagent.project.service.ProjectService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Slide-level edits of a generated deck: edit one slide's text, have the model rewrite one
 * slide, insert / delete / move slides. Every change re-renders the deck. {@link #revise} saves it
 * straight away as a new slides version; {@link DeckDraftService} keeps changes in a draft until
 * the teacher saves.
 */
@Service
public class DeckRevisionService {

    static final int MAX_SLIDES = 80;
    /** Set on every deck so an edited version can find the generation job (and its selected materials) it came from. */
    static final String ORIGIN_FIELD = "originGenerationJobId";
    private static final Logger log = LoggerFactory.getLogger(DeckRevisionService.class);
    private static final Set<String> EDITABLE_TYPES = Set.of(
            ArtifactType.COURSEWARE_PPTX.name(), ArtifactType.COURSEWARE_SVG_PAGES.name());

    private final ArtifactRepository artifactRepository;
    private final GenerationSourceRepository generationSourceRepository;
    private final ObjectStorageAdapter objectStorageAdapter;
    private final ProjectService projectService;
    private final ArtifactRevisionService artifactRevisionService;
    private final SlideDeckGenerationService slideDeckGenerationService;
    private final PptMasterClient pptMasterClient;
    private final CoursewareRenderer coursewareRenderer;
    private final ObjectMapper objectMapper;
    private final GenerationJobRepository generationJobRepository;
    private final GenerationSourceSelectionResolver sourceSelectionResolver;
    private final GenerationInputAssembler generationInputAssembler;
    private final AiRequestAssembler aiRequestAssembler;
    private final PreferenceService preferences;
    private final EditCandidateRanker ranker;
    private final SlidePatchWriter patchWriter;

    public DeckRevisionService(ArtifactRepository artifactRepository,
                               GenerationSourceRepository generationSourceRepository,
                               ObjectStorageAdapter objectStorageAdapter,
                               ProjectService projectService,
                               ArtifactRevisionService artifactRevisionService,
                               SlideDeckGenerationService slideDeckGenerationService,
                               PptMasterClient pptMasterClient,
                               CoursewareRenderer coursewareRenderer,
                               ObjectMapper objectMapper,
                               GenerationJobRepository generationJobRepository,
                               GenerationSourceSelectionResolver sourceSelectionResolver,
                               GenerationInputAssembler generationInputAssembler,
                               AiRequestAssembler aiRequestAssembler,
                               PreferenceService preferences,
                               EditCandidateRanker ranker,
                               SlidePatchWriter patchWriter) {
        this.artifactRepository = artifactRepository;
        this.generationSourceRepository = generationSourceRepository;
        this.objectStorageAdapter = objectStorageAdapter;
        this.projectService = projectService;
        this.artifactRevisionService = artifactRevisionService;
        this.slideDeckGenerationService = slideDeckGenerationService;
        this.pptMasterClient = pptMasterClient;
        this.coursewareRenderer = coursewareRenderer;
        this.objectMapper = objectMapper;
        this.generationJobRepository = generationJobRepository;
        this.sourceSelectionResolver = sourceSelectionResolver;
        this.generationInputAssembler = generationInputAssembler;
        this.aiRequestAssembler = aiRequestAssembler;
        this.preferences = preferences;
        this.ranker = ranker;
        this.patchWriter = patchWriter;
    }

    /** The editable deck behind a slides version (the PPTX or its SVG pages). */
    public JsonNode getDeck(String artifactId) {
        ArtifactEntity artifact = requireArtifact(artifactId);
        projectService.requireReadableProject(artifact.getProjectId());
        return loadDeck(artifact);
    }

    public DeckRevisionVO revise(String projectId, DeckRevisionRequest request) {
        ProjectEntity project = projectService.requireWritableProject(projectId);
        ObjectNode deck = baseDeck(projectId, request.baseArtifactId());
        List<String> warnings = new ArrayList<>();
        applyChange(project, deck, request, warnings);
        byte[] deckJson = toBytes(deck);
        GenerationJobEntity job = artifactRevisionService.newDeckJob(projectId, deck.path("deckTitle").asText(""));
        List<RenderedArtifact> rendered = render(job, deckJson);
        List<ArtifactVO> saved = artifactRevisionService.saveDeckVersion(job, deckJson, rendered);
        return new DeckRevisionVO(saved, deck.path("slides").size(), List.copyOf(warnings));
    }

    /** An editable copy of the deck behind a ready slides version of this lesson. */
    ObjectNode baseDeck(String projectId, String baseArtifactId) {
        ArtifactEntity base = requireArtifact(baseArtifactId);
        if (!projectId.equals(base.getProjectId())) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "This file belongs to another lesson.");
        }
        if (!ArtifactStatus.READY.name().equals(base.getStatus())) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "This slides version is not ready.");
        }
        ObjectNode deck = loadDeck(base).deepCopy();
        if (deck.path(ORIGIN_FIELD).asText("").isBlank()) {
            deck.put(ORIGIN_FIELD, base.getGenerationJobId());
        }
        return deck;
    }

    /** Applies one change to {@code deck} in place. */
    void applyChange(ProjectEntity project, ObjectNode deck, DeckRevisionRequest request, List<String> warnings) {
        SlidePatch.ensureIds(deck);
        ArrayNode slides = (ArrayNode) deck.path("slides");
        String operation = request.operation().trim().toLowerCase();
        int version = SlidePatch.version(deck);
        switch (operation) {
            case "edit", "choose" -> edit(slides, request);
            case "rewrite" -> rewrite(project, deck, slides, request, warnings);
            case "insert" -> insert(project, deck, slides, request, warnings);
            case "delete" -> delete(slides, request);
            case "move" -> move(slides, request);
            case "patch" -> patch(deck, slides, request);
            case "lock", "unlock" -> lock(slides, request, "lock".equals(operation));
            default -> throw new AppException(ErrorCode.VALIDATION_ERROR, "Unknown change '" + request.operation()
                    + "'. Use edit, rewrite, insert, delete, move, patch, lock or unlock.");
        }
        renumber(slides);
        SlidePatch.ensureIds(deck);
        if (SlidePatch.version(deck) == version) {
            deck.put(SlidePatch.VERSION, version + 1); // a patch raises it itself
        }
    }

    /** Applies a Patch.v1 to slide {@code index}; only that slide's elements may be written. */
    private void patch(ObjectNode deck, ArrayNode slides, DeckRevisionRequest request) {
        int index = requireIndex(slides, request.index());
        if (request.patch() == null || !request.patch().isObject()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Send the change as a Patch.v1 object.");
        }
        Set<String> allowed = new java.util.HashSet<>();
        SlidePatch.elements(slides.get(index - 1)).keySet().forEach(id -> allowed.add(id + "/" + SlidePatch.FIELD));
        try {
            SlidePatch.apply(objectMapper, deck, request.patch(), allowed);
        } catch (SlidePatch.Rejected ex) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, ex.getMessage());
        }
        ((ObjectNode) deck.path("slides").get(index - 1)).remove("needsFix");
    }

    private void lock(ArrayNode slides, DeckRevisionRequest request, boolean lock) {
        int index = requireIndex(slides, request.index());
        ObjectNode slide = (ObjectNode) slides.get(index - 1);
        String part = request.part() == null || request.part().isBlank() ? "all" : request.part().trim();
        if (!"all".equals(part)) {
            requirePart(slide, index, part);
        }
        SlidePatch.lock(slide, part, lock);
    }

    private static void requirePart(JsonNode slide, int index, String part) {
        if (!"title".equals(part) && !"notes".equals(part) && !slide.path("slots").has(part)) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Slide " + index + " has no part '" + part + "'.");
        }
    }

    /** Short description of a change, shown next to Undo. */
    static String describe(DeckRevisionRequest request) {
        Integer index = request.index();
        return switch (request.operation().trim().toLowerCase()) {
            case "edit" -> "Edited slide " + index;
            case "rewrite", "choose" -> "AI rewrote slide " + index;
            case "insert" -> "Added slide " + ((index == null ? 0 : index) + 1);
            case "delete" -> "Deleted slide " + index;
            case "move" -> "Moved slide " + index + " to position " + request.toIndex();
            case "patch" -> "Changed part of slide " + index;
            case "lock" -> "Locked " + (request.part() == null || request.part().isBlank() ? "" : "part of ") + "slide " + index;
            case "unlock" -> "Unlocked " + (request.part() == null || request.part().isBlank() ? "" : "part of ") + "slide " + index;
            default -> "Changed the slides";
        };
    }

    private void edit(ArrayNode slides, DeckRevisionRequest request) {
        int index = requireIndex(slides, request.index());
        if (request.slide() == null || !request.slide().isObject()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Send the edited slide.");
        }
        ObjectNode current = (ObjectNode) slides.get(index - 1);
        ObjectNode edited = ((ObjectNode) request.slide()).deepCopy();
        edited.remove("needsFix"); // the teacher has looked at it
        // The layout decides which slots exist; text edits keep it.
        edited.put("layout", current.path("layout").asText("content"));
        edited.put("index", index);
        // the slide keeps its identity and locks; a teacher's own edit may change locked text
        edited.set(SlidePatch.SLIDE_ID, current.get(SlidePatch.SLIDE_ID));
        edited.remove(List.of(SlidePatch.LOCKED, SlidePatch.LOCKED_PARTS));
        if (current.has(SlidePatch.LOCKED)) {
            edited.set(SlidePatch.LOCKED, current.get(SlidePatch.LOCKED));
        }
        if (current.has(SlidePatch.LOCKED_PARTS)) {
            edited.set(SlidePatch.LOCKED_PARTS, current.get(SlidePatch.LOCKED_PARTS));
        }
        if (!edited.path("slots").isObject()) {
            edited.putObject("slots");
        }
        if (edited.path("title").asText("").isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Slide " + index + " needs a title.");
        }
        if (pptMasterClient.enabled()) {
            List<String> errors = pptMasterClient.check(edited).issues().stream()
                    .filter(PptMasterClient.Issue::isError)
                    .map(issue -> issue.message())
                    .toList();
            if (!errors.isEmpty()) {
                throw new AppException(ErrorCode.VALIDATION_ERROR,
                        "Slide " + index + " does not fit the layout: " + String.join("; ", errors));
            }
        }
        slides.set(index - 1, edited);
    }

    private void rewrite(ProjectEntity project, ObjectNode deck, ArrayNode slides, DeckRevisionRequest request,
                         List<String> warnings) {
        int count = ranker.enabled() ? ranker.candidates() : 1;
        List<Candidate> written = writeCandidates(project, deck, slides, request, count);
        int index = requireIndex(slides, request.index());
        EditCandidateRanker.Choice choice = ranker.choose(deckTitle(deck), request.instruction().trim(),
                preferences.forPrompt(project.getId()), slides.get(index - 1),
                written.stream().map(candidate -> (JsonNode) candidate.slide()).toList());
        Candidate chosen = written.get(choice.index());
        warnings.addAll(chosen.warnings());
        slides.set(index - 1, chosen.slide());
    }

    /**
     * Versions of one slide for a teacher's Ask AI request, for the teacher to choose from; the deck is
     * not changed. Each has a preview and the ranking model's score; {@code recommended} is the best.
     */
    public DeckCandidatesVO candidates(ProjectEntity project, ObjectNode deck, DeckRevisionRequest request) {
        SlidePatch.ensureIds(deck);
        ArrayNode slides = (ArrayNode) deck.path("slides");
        int index = requireIndex(slides, request.index());
        List<Candidate> written = writeCandidates(project, deck, slides, request, ranker.candidates());
        EditCandidateRanker.Choice choice = ranker.choose(deckTitle(deck), request.instruction().trim(),
                preferences.forPrompt(project.getId()), slides.get(index - 1),
                written.stream().map(candidate -> (JsonNode) candidate.slide()).toList());
        List<CompletableFuture<String>> previews = written.stream()
                .map(candidate -> CompletableFuture.supplyAsync(() -> preview(candidate.slide()))).toList();
        List<DeckCandidatesVO.Option> options = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        for (int i = 0; i < written.size(); i++) {
            Integer score = i < choice.scores().size() ? choice.scores().get(i) : null;
            options.add(new DeckCandidatesVO.Option(written.get(i).slide(), previews.get(i).join(), score,
                    written.get(i).patch()));
            written.get(i).warnings().forEach(warning -> {
                if (!warnings.contains(warning)) {
                    warnings.add(warning);
                }
            });
        }
        if (written.size() < ranker.candidates()) {
            warnings.add("Only " + written.size() + " clearly different version" + (written.size() == 1 ? "" : "s")
                    + " could be written.");
        }
        return new DeckCandidatesVO(index, options, choice.index(), warnings);
    }

    /** The slide as the teacher will see it, or null without a pptmaster-service. */
    private String preview(ObjectNode slide) {
        if (!pptMasterClient.enabled()) {
            return null;
        }
        try {
            return pptMasterClient.check(slide).svg();
        } catch (RuntimeException ex) {
            log.warn("Preview of a candidate slide failed: {}", ex.getMessage());
            return null;
        }
    }

    /** Asks for each version after the first to differ, so the teacher gets real alternatives. */
    static final List<String> VARIANT_HINTS = List.of(
            "",
            "This is a second version for the teacher to choose from. Keep everything the request does not ask "
                    + "to change exactly as it is; vary only how you carry out the request, for example a different "
                    + "question, example or wording for the part that changes.",
            "This is a third version for the teacher to choose from. Keep everything the request does not ask "
                    + "to change exactly as it is; carry out the request in a clearly different way from the obvious "
                    + "one, for example a different form (question, short task, table) or level of detail.");
    private static final String RETRY_HINT = "Your previous attempt was almost the same as another version. "
            + "Make the part you change visibly different, still doing only what the teacher asked.";

    /**
     * Writes {@code count} versions of the slide in parallel. A version (almost) the same as an earlier
     * one is written once more with a stronger hint and dropped if it is still the same, so the versions
     * returned always differ. Fails only when none could be written.
     */
    private List<Candidate> writeCandidates(ProjectEntity project, ObjectNode deck, ArrayNode slides,
                                            DeckRevisionRequest request, int count) {
        int index = requireIndex(slides, request.index());
        String instruction = requireInstruction(request);
        ObjectNode current = (ObjectNode) slides.get(index - 1);
        String part = request.part() == null || request.part().isBlank() ? "all" : request.part().trim();
        if (!"all".equals(part)) {
            requirePart(current, index, part);
        }
        if (current.path(SlidePatch.LOCKED).asBoolean(false)) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "Slide " + index + " is locked. Unlock it to let the AI change it.");
        }
        if (!"all".equals(part) && SlidePatch.locked(current, SlidePatch.elementId(current, part))) {
            throw new AppException(ErrorCode.STATUS_CONFLICT,
                    "The " + partLabel(part) + " of slide " + index + " is locked. Unlock it to let the AI change it.");
        }
        boolean patching = !"all".equals(part) && patchWriter.enabled();
        JsonNode preferenceNotes = patching ? preferences.forPrompt(project.getId()) : null;
        String modelInstruction = "all".equals(part) ? instruction
                : "Change only the " + partLabel(part) + " of this slide and keep every other part exactly as it is. "
                + "Teacher's request: " + instruction;
        ObjectNode outline = objectMapper.createObjectNode();
        outline.put("index", index);
        outline.put("layout", current.path("layout").asText("content"));
        outline.put("title", current.path("title").asText(""));
        outline.putArray("points").add(instruction);
        outline.put("notes", current.path("notes").asText(""));
        AiCoursewareGenerateRequest context = context(project, deck);
        String title = deckTitle(deck);
        int total = slides.size();
        java.util.function.BiFunction<String, Double, CompletableFuture<Candidate>> write = (hint, temperature) ->
                CompletableFuture.supplyAsync(() -> {
                    List<String> own = new ArrayList<>();
                    if (patching) {
                        return patchCandidate(deck, index, part, hint.isEmpty() ? instruction : instruction + "\n\n" + hint,
                                preferenceNotes, temperature, own);
                    }
                    String asked = hint.isEmpty() ? modelInstruction : modelInstruction + "\n\n" + hint;
                    ObjectNode rewritten = count == 1 && temperature == null
                            ? slideDeckGenerationService.reviseSlide(context, title, outline, total, current, asked, own)
                            : slideDeckGenerationService.reviseSlide(context, title, outline, total, current, asked, own,
                            temperature);
                    ObjectNode result = "all".equals(part) ? keepLocked(current, rewritten, own)
                            : mergePart(current, rewritten, part, own);
                    return new Candidate(result, own, null);
                });
        List<CompletableFuture<Candidate>> futures = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            futures.add(write.apply(VARIANT_HINTS.get(Math.min(i, VARIANT_HINTS.size() - 1)), ranker.temperature(i)));
        }
        List<Candidate> written = new ArrayList<>();
        List<Integer> duplicates = new ArrayList<>();
        RuntimeException failure = null;
        for (int i = 0; i < futures.size(); i++) {
            try {
                Candidate candidate = futures.get(i).join();
                if (sameAsAny(candidate, written, "notes".equals(part))) {
                    duplicates.add(i);
                } else {
                    written.add(candidate);
                }
            } catch (CompletionException ex) {
                failure = ex.getCause() instanceof RuntimeException runtime ? runtime : ex;
            }
        }
        if (written.isEmpty()) {
            throw failure != null ? failure : new AppException(ErrorCode.SERVICE_UNAVAILABLE, "The slide could not be rewritten.");
        }
        List<CompletableFuture<Candidate>> retries = duplicates.stream()
                .map(i -> write.apply(VARIANT_HINTS.get(Math.min(i, VARIANT_HINTS.size() - 1)) + " " + RETRY_HINT, 1.0))
                .toList();
        for (CompletableFuture<Candidate> retry : retries) {
            try {
                Candidate candidate = retry.join();
                if (!sameAsAny(candidate, written, "notes".equals(part))) {
                    written.add(candidate);
                }
            } catch (CompletionException ex) {
                log.warn("Rewriting a duplicate candidate failed: {}", ex.getMessage());
            }
        }
        return written;
    }

    /**
     * One version of a one-part change: the operations model writes a Patch.v1 for that part only, and the
     * executor checks it (version, element, lock, allowed field, value type, old-value hash) on a copy
     * of the deck. The teacher's choice applies the same patch to the draft, checked again.
     */
    private Candidate patchCandidate(ObjectNode deck, int index, String part, String instruction, JsonNode notes,
                                     Double temperature, List<String> warnings) {
        ObjectNode current = (ObjectNode) deck.path("slides").get(index - 1);
        String elementId = SlidePatch.elementId(current, part);
        List<String> locked = SlidePatch.elements(current).keySet().stream()
                .filter(id -> SlidePatch.locked(current, id)).toList();
        java.util.Map<String, String> hashes = SlidePatch.hashes(objectMapper, current);
        JsonNode patch = patchWriter.write(new SlidePatchWriter.Input(instruction, notes,
                current.path(SlidePatch.SLIDE_ID).asText(), current.path("layout").asText("content"),
                SlidePatch.elements(current), hashes, List.of(elementId), locked,
                SlidePatch.version(deck)), temperature);
        // The model saw exactly these values; a miscopied hash is a transcription slip, not a stale value.
        // The hash stays pinned to what the model saw, so applying the patch later still detects a change.
        for (JsonNode op : patch.path("operations")) {
            String hash = hashes.get(op.path("element_id").asText());
            if (op.isObject() && hash != null && !hash.equals(op.path("old_value_hash").asText())) {
                log.info("Slide patch: corrected the copied hash of {}", op.path("element_id").asText());
                ((ObjectNode) op).put("old_value_hash", hash);
            }
        }
        ObjectNode copy = deck.deepCopy();
        try {
            SlidePatch.apply(objectMapper, copy, patch, Set.of(elementId + "/" + SlidePatch.FIELD));
        } catch (SlidePatch.Rejected ex) {
            log.info("Slide patch rejected ({}): {}", ex.reason(), ex.getMessage());
            throw new AppException(ErrorCode.STATUS_CONFLICT, ex.getMessage());
        }
        if (patch.path("operations").isEmpty()) {
            warnings.add("The AI left the " + partLabel(part) + " unchanged.");
        }
        ObjectNode result = (ObjectNode) copy.path("slides").get(index - 1);
        result.remove("needsFix");
        if (pptMasterClient.enabled()) {
            pptMasterClient.check(result).issues().stream().filter(PptMasterClient.Issue::isError)
                    .forEach(issue -> warnings.add("Slide " + index + " may not fit its layout: " + issue.message()));
        }
        return new Candidate(result, warnings, patch);
    }

    /** A whole-slide rewrite keeps the slide's id and puts back any locked part. */
    private ObjectNode keepLocked(ObjectNode current, ObjectNode rewritten, List<String> warnings) {
        ObjectNode result = rewritten.deepCopy();
        result.set(SlidePatch.SLIDE_ID, current.get(SlidePatch.SLIDE_ID));
        if (current.has(SlidePatch.LOCKED_PARTS)) {
            result.set(SlidePatch.LOCKED_PARTS, current.get(SlidePatch.LOCKED_PARTS));
            for (JsonNode lockedPart : current.path(SlidePatch.LOCKED_PARTS)) {
                String key = lockedPart.asText();
                if (key.startsWith("slots.")) {
                    String slot = key.substring("slots.".length());
                    if (current.path("slots").has(slot) && result.path("slots").isObject()) {
                        ((ObjectNode) result.path("slots")).set(slot, current.path("slots").get(slot));
                    }
                } else if (current.has(key)) {
                    result.set(key, current.get(key));
                }
            }
            warnings.add("Locked parts of the slide were kept as they were.");
        }
        return result;
    }

    private static boolean sameAsAny(Candidate candidate, List<Candidate> others, boolean notes) {
        return others.stream().anyMatch(other -> nearlySame(candidate.slide(), other.slide(), notes));
    }

    /**
     * Two versions count as the same when their visible words (title and slots, ignoring case, spacing
     * and punctuation) are equal or overlap by at least 95%. With {@code notes} (a notes-only request)
     * the speaker notes are compared instead.
     */
    static boolean nearlySame(JsonNode a, JsonNode b, boolean notes) {
        List<String> left = notes ? words(a.path("notes").asText("")) : visibleWords(a);
        List<String> right = notes ? words(b.path("notes").asText("")) : visibleWords(b);
        if (left.equals(right)) {
            return true;
        }
        java.util.Set<String> union = new java.util.HashSet<>(left);
        union.addAll(right);
        java.util.Set<String> common = new java.util.HashSet<>(left);
        common.retainAll(new java.util.HashSet<>(right));
        return !union.isEmpty() && (double) common.size() / union.size() >= 0.95;
    }

    private static List<String> visibleWords(JsonNode slide) {
        StringBuilder text = new StringBuilder(slide.path("title").asText("")).append(' ');
        collectText(slide.path("slots"), text);
        return words(text.toString());
    }

    private static List<String> words(String text) {
        return java.util.Arrays.stream(text.toLowerCase(java.util.Locale.ROOT).split("[^\\p{L}\\p{N}]+"))
                .filter(word -> !word.isEmpty()).toList();
    }

    private static void collectText(JsonNode node, StringBuilder text) {
        if (node.isTextual()) {
            text.append(node.asText()).append(' ');
        } else if (node.isContainerNode()) {
            node.forEach(child -> collectText(child, text));
        }
    }

    private record Candidate(ObjectNode slide, List<String> warnings, JsonNode patch) {}

    /** Takes only the selected part from the model's slide; everything else stays as the teacher had it. */
    private ObjectNode mergePart(ObjectNode current, ObjectNode rewritten, String part, List<String> warnings) {
        ObjectNode merged = current.deepCopy();
        switch (part) {
            case "title" -> merged.put("title", rewritten.path("title").asText(current.path("title").asText("")));
            case "notes" -> merged.put("notes", rewritten.path("notes").asText(current.path("notes").asText("")));
            default -> {
                JsonNode slot = rewritten.path("slots").get(part);
                if (slot == null || slot.isNull()) {
                    warnings.add("The AI did not return the " + partLabel(part) + "; it was left unchanged.");
                } else {
                    ((ObjectNode) merged.path("slots")).set(part, slot);
                }
            }
        }
        return merged;
    }

    private static String partLabel(String part) {
        return switch (part) {
            case "title" -> "title";
            case "notes" -> "speaker notes";
            case "left" -> "left column";
            case "right" -> "right column";
            default -> part + " area";
        };
    }

    private void insert(ProjectEntity project, ObjectNode deck, ArrayNode slides, DeckRevisionRequest request,
                        List<String> warnings) {
        if (slides.size() >= MAX_SLIDES) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "A deck can have at most " + MAX_SLIDES + " slides.");
        }
        int after = request.index() == null ? slides.size() : request.index();
        if (after < 0 || after > slides.size()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Choose where to add the slide (0–" + slides.size() + ").");
        }
        String instruction = requireInstruction(request);
        String layout = request.layout() == null || request.layout().isBlank() ? "content" : request.layout().trim();
        if (!SlideOutlineInspector.LAYOUTS.contains(layout)) {
            throw new AppException(ErrorCode.VALIDATION_ERROR,
                    "Unknown layout '" + layout + "'. Use one of " + SlideOutlineInspector.LAYOUTS + ".");
        }
        ObjectNode outline = objectMapper.createObjectNode();
        outline.put("index", after + 1);
        outline.put("layout", layout);
        outline.putArray("points").add(instruction);
        ObjectNode slide = slideDeckGenerationService.reviseSlide(
                context(project, deck), deckTitle(deck), outline, slides.size() + 1, null, instruction, warnings);
        slides.insert(after, slide);
    }

    private void delete(ArrayNode slides, DeckRevisionRequest request) {
        int locked = requireIndex(slides, request.index());
        if (slides.get(locked - 1).path(SlidePatch.LOCKED).asBoolean(false)) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "Slide " + locked + " is locked. Unlock it before deleting it.");
        }
        int index = requireIndex(slides, request.index());
        if (slides.size() == 1) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "A deck needs at least one slide.");
        }
        slides.remove(index - 1);
    }

    private void move(ArrayNode slides, DeckRevisionRequest request) {
        int from = requireIndex(slides, request.index());
        int to = requireIndex(slides, request.toIndex());
        if (from == to) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "The slide is already at position " + to + ".");
        }
        JsonNode slide = slides.remove(from - 1);
        slides.insert(to - 1, slide);
    }

    List<RenderedArtifact> render(GenerationJobEntity job, byte[] deckJson) {
        GenerationSourceEntity source = new GenerationSourceEntity();
        source.setId("src_deck_revision");
        source.setProjectId(job.getProjectId());
        source.setGenerationJobId(job.getId());
        source.setSourceType(GenerationSourceType.COURSEWARE_DECK_JSON.name());
        source.setFileName("courseware-deck.json");
        return coursewareRenderer.renderAll(new GenerationRenderRequest(job, source, deckJson));
    }

    private JsonNode loadDeck(ArtifactEntity artifact) {
        if (!EDITABLE_TYPES.contains(artifact.getArtifactType())) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Only slides made as PowerPoint can be edited here.");
        }
        GenerationSourceEntity source = generationSourceRepository
                .listByGenerationJob(artifact.getGenerationJobId(), 1, 100).stream()
                .filter(item -> GenerationSourceType.COURSEWARE_DECK_JSON.name().equals(item.getSourceType()))
                .max(Comparator.comparing(item -> item.getVersionNo() == null ? 0 : item.getVersionNo()))
                .orElseThrow(() -> new AppException(ErrorCode.STATUS_CONFLICT,
                        "This slides version has no editable slide data. Generate the slides again to edit them."));
        try {
            JsonNode deck = objectMapper.readTree(objectStorageAdapter.readObject(source.getStoragePath()));
            if (deck == null || !deck.isObject() || !deck.path("slides").isArray() || deck.path("slides").isEmpty()) {
                throw new AppException(ErrorCode.STATUS_CONFLICT, "The slide data of this version is empty.");
            }
            SlidePatch.ensureIds((ObjectNode) deck);
            return deck;
        } catch (IOException ex) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "The slide data of this version cannot be read.");
        }
    }

    private ArtifactEntity requireArtifact(String artifactId) {
        return artifactRepository.findById(artifactId)
                .orElseThrow(() -> new AppException(ErrorCode.ARTIFACT_NOT_FOUND));
    }

    private int requireIndex(ArrayNode slides, Integer index) {
        if (index == null || index < 1 || index > slides.size()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Choose a slide between 1 and " + slides.size() + ".");
        }
        return index;
    }

    private String requireInstruction(DeckRevisionRequest request) {
        String instruction = request.instruction() == null ? "" : request.instruction().trim();
        if (instruction.isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Describe what the slide should say.");
        }
        return instruction;
    }

    private void renumber(ArrayNode slides) {
        for (int i = 0; i < slides.size(); i++) {
            ((ObjectNode) slides.get(i)).put("index", i + 1);
        }
    }

    private String deckTitle(JsonNode deck) {
        String title = deck.path("deckTitle").asText("");
        return title.isBlank() ? "Slides" : title;
    }

    /**
     * Teaching context for the model: the materials, fragments and lesson profile selected for
     * the generation this deck came from, plus the deck as it stands now.
     */
    private AiCoursewareGenerateRequest context(ProjectEntity project, ObjectNode deck) {
        AiCoursewareGenerateRequest base = originalContext(project, deck.path(ORIGIN_FIELD).asText(""));
        if (base == null) {
            AiProjectSummary summary = new AiProjectSummary(
                    project.getId(), project.getName(), project.getSubject(), project.getGradeLevel(),
                    project.getSemester(), project.getChapterTitle(), project.getDescription(),
                    project.getTags() == null || project.getTags().isBlank() ? List.of()
                            : Arrays.stream(project.getTags().split("[,，]")).map(String::trim).filter(t -> !t.isEmpty()).toList());
            AiGenerationSummary generation = new AiGenerationSummary(
                    null, "SLIDE_DECK", "COURSEWARE", deckTitle(deck), "RUNNING", null, null);
            base = new AiCoursewareGenerateRequest(summary, generation, null, null, List.of(), List.of(), List.of(), null);
        }
        ObjectNode profile = base.contentProfile() != null && base.contentProfile().isObject()
                ? ((ObjectNode) base.contentProfile()).deepCopy()
                : objectMapper.createObjectNode();
        // Current preferences, not the job snapshot: one saved a minute ago applies to the next change.
        profile.remove("teacherPreferences");
        ArrayNode saved = preferences.forPrompt(project.getId());
        if (!saved.isEmpty()) {
            profile.set("teacherPreferences", saved);
        }
        ArrayNode currentDeck = profile.putArray("currentDeck");
        deck.path("slides").forEach(slide -> currentDeck.addObject()
                .put("index", slide.path("index").asInt())
                .put("layout", slide.path("layout").asText(""))
                .put("title", slide.path("title").asText("")));
        return new AiCoursewareGenerateRequest(base.project(), base.generation(), profile, base.renderOptions(),
                base.selectedMaterials(), base.selectedFragments(), base.selectedTranscriptSegments(),
                base.styleRequirements());
    }

    /** Rebuilds the request the original generation used; null when that job or its selection is gone. */
    private AiCoursewareGenerateRequest originalContext(ProjectEntity project, String originJobId) {
        if (originJobId == null || originJobId.isBlank()) {
            return null;
        }
        try {
            GenerationJobEntity job = generationJobRepository.findById(originJobId).orElse(null);
            if (job == null || !GenerationOutputType.COURSEWARE.name().equals(job.getOutputType())
                    || !project.getId().equals(job.getProjectId())) {
                return null;
            }
            var resolution = sourceSelectionResolver.resolve(project, readJson(job.getSourceSelection()));
            var input = generationInputAssembler.assemble(project, job, readJson(job.getContentProfile()),
                    readJson(job.getRenderOptions()), resolution);
            return aiRequestAssembler.toCoursewareRequest(input);
        } catch (RuntimeException ex) {
            log.warn("deck revision: could not rebuild the context of generation job {}: {}", originJobId, ex.getMessage());
            return null;
        }
    }

    private JsonNode readJson(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(raw);
        } catch (IOException ex) {
            return null;
        }
    }

    byte[] toBytes(JsonNode deck) {
        try {
            return objectMapper.writeValueAsBytes(deck);
        } catch (IOException ex) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "Could not save the slide data.");
        }
    }
}
