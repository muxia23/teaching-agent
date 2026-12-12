package com.teachingagent.preference;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.teachingagent.auth.security.CurrentUserContext;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.course.SemesterCourseMapper;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.project.service.ProjectService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Teacher preference memory. The judge model proposes; the teacher confirms; saved preferences go into
 * the slide prompts as {@code contentProfile.teacherPreferences}.
 */
@Service
public class PreferenceService {

    static final int PROMPT_LIMIT = 12;
    static final int MAX_STATEMENT = 200;
    private static final int MAX_SOURCE = 1000;
    static final Set<String> CATEGORIES = Set.of(
            "density", "structure", "examples", "interaction", "language", "visual", "method", "other");
    private static final Set<String> SOURCES = Set.of("revision", "generation");

    public record PreferenceView(String id, String courseId, String courseName, String category, String statement,
                                 String sourceText, boolean active, int hits, OffsetDateTime updatedAt) {}
    public record CandidateView(String id, String courseId, String courseName, String category, String statement,
                                String sourceText, String relation, PreferenceView related, OffsetDateTime createdAt) {}
    public record Overview(List<PreferenceView> preferences, List<CandidateView> pending) {}

    private final PreferenceMapper mapper;
    private final PreferenceJudge judge;
    private final SemesterCourseMapper courses;
    private final ProjectService projects;
    private final TimeProvider clock;
    private final ObjectMapper json;

    public PreferenceService(PreferenceMapper mapper, PreferenceJudge judge, SemesterCourseMapper courses,
                             ProjectService projects, TimeProvider clock, ObjectMapper json) {
        this.mapper = mapper;
        this.judge = judge;
        this.courses = courses;
        this.projects = projects;
        this.clock = clock;
        this.json = json;
    }

    public Overview overview() {
        String owner = currentOwner();
        Map<String, String> courseNames = courseNames(owner);
        List<PreferenceMapper.Preference> saved = mapper.preferences(owner);
        Map<String, PreferenceMapper.Preference> byId = saved.stream()
                .collect(Collectors.toMap(PreferenceMapper.Preference::id, Function.identity()));
        List<CandidateView> pending = mapper.openCandidates(owner).stream()
                .filter(candidate -> "PENDING".equals(candidate.status()))
                .map(candidate -> view(candidate, byId.get(candidate.relatedId()), courseNames))
                .toList();
        return new Overview(saved.stream().map(preference -> view(preference, courseNames)).toList(), pending);
    }

    /**
     * Looks for a lasting preference in what the teacher just wrote for a lesson.
     *
     * @return the candidate to show the teacher now, or null when there is nothing to ask
     */
    public CandidateView signal(String projectId, String text, String source) {
        projects.requireWritableProject(projectId);
        String owner = currentOwner();
        String words = text == null ? "" : text.strip();
        if (words.length() < 4) {
            return null;
        }
        words = words.length() > MAX_SOURCE ? words.substring(0, MAX_SOURCE) : words;
        String kind = source == null ? "" : source.trim().toLowerCase(Locale.ROOT);
        if (!SOURCES.contains(kind)) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Source must be revision or generation.");
        }
        String courseId = ownedCourseOf(projectId, owner);
        Map<String, String> courseNames = courseNames(owner);
        List<PreferenceMapper.Preference> saved = mapper.preferences(owner).stream()
                .filter(PreferenceMapper.Preference::active).toList();
        List<PreferenceMapper.Candidate> open = mapper.openCandidates(owner);
        List<PreferenceJudge.Known> known = new ArrayList<>();
        saved.forEach(item -> known.add(new PreferenceJudge.Known(item.id(), item.statement(),
                scopeLabel(item.courseId(), courseNames))));
        open.forEach(item -> known.add(new PreferenceJudge.Known(item.id(), item.statement(), "waiting")));
        PreferenceJudge.Verdict verdict = judge.judge(
                "revision".equals(kind) ? "an instruction to change a slide" : "requirements for a new slide deck",
                words, known);
        return apply(verdict, owner, courseId, projectId, words, saved, open, courseNames);
    }

    /** Turns a verdict into at most one candidate; see the design doc for the rules. */
    CandidateView apply(PreferenceJudge.Verdict verdict, String owner, String courseId, String projectId, String words,
                        List<PreferenceMapper.Preference> saved, List<PreferenceMapper.Candidate> open,
                        Map<String, String> courseNames) {
        if (verdict == null || !verdict.isPreference() || !verdict.lasting()
                || verdict.statement() == null || verdict.statement().isBlank()) {
            return null;
        }
        Map<String, PreferenceMapper.Preference> savedById = saved.stream()
                .collect(Collectors.toMap(PreferenceMapper.Preference::id, Function.identity()));
        Map<String, PreferenceMapper.Candidate> openById = open.stream()
                .collect(Collectors.toMap(PreferenceMapper.Candidate::id, Function.identity()));
        String relation = verdict.relation() == null ? "NEW" : verdict.relation().trim().toUpperCase(Locale.ROOT);
        String relatedId = verdict.relatedId();
        if ("DUPLICATE".equals(relation)) {
            if (savedById.containsKey(relatedId)) {
                mapper.addHit(relatedId, owner);
                return null;
            }
            PreferenceMapper.Candidate candidate = openById.get(relatedId);
            if (candidate != null) {
                if ("WATCHING".equals(candidate.status())) {
                    mapper.setCandidateStatus(candidate.id(), owner, "PENDING", null);
                }
                return view(candidate, savedById.get(candidate.relatedId()), courseNames);
            }
            relation = "NEW";
        }
        if (!Set.of("CONFLICT", "REFINE").contains(relation) || !savedById.containsKey(relatedId)) {
            relation = "NEW";
            relatedId = null;
        }
        String category = verdict.category() == null ? "other" : verdict.category().trim().toLowerCase(Locale.ROOT);
        String statement = verdict.statement().strip();
        boolean watch = "NEW".equals(relation) && "low".equalsIgnoreCase(verdict.confidence());
        var candidate = new PreferenceMapper.Candidate(id("cand"), owner, courseId, projectId,
                CATEGORIES.contains(category) ? category : "other",
                statement.length() > MAX_STATEMENT ? statement.substring(0, MAX_STATEMENT) : statement,
                words, relation, relatedId, watch ? "WATCHING" : "PENDING", clock.now(), null);
        mapper.insertCandidate(candidate);
        return watch ? null : view(candidate, savedById.get(relatedId), courseNames);
    }

    /**
     * The teacher's answer to a candidate. ACCEPT saves it (replacing the preference it conflicts with or
     * refines, in that preference's scope), ACCEPT_COURSE saves it for the lesson's course only and keeps
     * the old one, REJECT drops it.
     */
    @Transactional
    public Overview resolve(String candidateId, String action) {
        String owner = currentOwner();
        PreferenceMapper.Candidate candidate = mapper.lockCandidate(candidateId, owner);
        if (candidate == null) {
            throw new AppException(ErrorCode.PREFERENCE_NOT_FOUND);
        }
        if (!"PENDING".equals(candidate.status()) && !"WATCHING".equals(candidate.status())) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "This suggestion was already answered.");
        }
        OffsetDateTime now = clock.now();
        String choice = action == null ? "" : action.trim().toUpperCase(Locale.ROOT);
        switch (choice) {
            case "ACCEPT" -> {
                PreferenceMapper.Preference old = candidate.relatedId() == null ? null
                        : mapper.preference(candidate.relatedId(), owner);
                if (old != null) {
                    mapper.updatePreference(old.id(), owner, old.statement(), false, now);
                }
                save(candidate, old == null ? null : old.courseId(), now);
            }
            case "ACCEPT_COURSE" -> {
                if (candidate.courseId() == null) {
                    throw new AppException(ErrorCode.VALIDATION_ERROR, "This lesson is not part of a course.");
                }
                save(candidate, candidate.courseId(), now);
            }
            case "REJECT" -> { }
            default -> throw new AppException(ErrorCode.VALIDATION_ERROR,
                    "Use ACCEPT, ACCEPT_COURSE or REJECT.");
        }
        mapper.setCandidateStatus(candidate.id(), owner, "REJECT".equals(choice) ? "REJECTED" : "ACCEPTED", now);
        return overview();
    }

    @Transactional
    public Overview update(String id, String statement, boolean active) {
        String owner = currentOwner();
        PreferenceMapper.Preference preference = mapper.preference(id, owner);
        if (preference == null) {
            throw new AppException(ErrorCode.PREFERENCE_NOT_FOUND);
        }
        String text = statement == null ? "" : statement.strip();
        if (text.isEmpty() || text.length() > MAX_STATEMENT) {
            throw new AppException(ErrorCode.VALIDATION_ERROR,
                    "Write the preference in 1 to " + MAX_STATEMENT + " characters.");
        }
        mapper.updatePreference(id, owner, text, active, clock.now());
        return overview();
    }

    @Transactional
    public Overview delete(String id) {
        String owner = currentOwner();
        mapper.detachCandidates(id, owner);
        if (mapper.deletePreference(id, owner) == 0) {
            throw new AppException(ErrorCode.PREFERENCE_NOT_FOUND);
        }
        return overview();
    }

    /**
     * The current teacher's active preferences for a lesson, for the prompt: course ones first, then
     * all-lesson ones, newest first, at most {@value #PROMPT_LIMIT}. Empty when there are none.
     */
    public ArrayNode forPrompt(String projectId) {
        ArrayNode list = json.createArrayNode();
        var user = CurrentUserContext.get();
        if (user == null) {
            return list;
        }
        var week = courses.findByProject(projectId);
        mapper.forLesson(user.id(), week == null ? null : week.courseId(), PROMPT_LIMIT)
                .forEach(item -> list.addObject().put("statement", item.statement())
                        .put("scope", item.courseId() == null ? "all lessons" : "this course"));
        return list;
    }

    private void save(PreferenceMapper.Candidate candidate, String courseId, OffsetDateTime now) {
        mapper.insertPreference(new PreferenceMapper.Preference(id("pref"), candidate.ownerId(), courseId,
                candidate.category(), candidate.statement(), candidate.sourceText(), true, 1, now, now));
    }

    private String ownedCourseOf(String projectId, String owner) {
        var week = courses.findByProject(projectId);
        if (week == null) {
            return null;
        }
        var course = courses.find(week.courseId());
        return course != null && owner.equals(course.ownerId()) ? course.id() : null;
    }

    private Map<String, String> courseNames(String owner) {
        Map<String, String> names = new HashMap<>();
        courses.list(owner).forEach(course -> names.put(course.id(), course.name() + " · " + course.semester()));
        return names;
    }

    private static String scopeLabel(String courseId, Map<String, String> courseNames) {
        return courseId == null ? "all lessons" : "course " + courseNames.getOrDefault(courseId, courseId);
    }

    private static PreferenceView view(PreferenceMapper.Preference item, Map<String, String> courseNames) {
        return new PreferenceView(item.id(), item.courseId(), item.courseId() == null ? null : courseNames.get(item.courseId()),
                item.category(), item.statement(), item.sourceText(), item.active(), item.hits(), item.updatedAt());
    }

    private static CandidateView view(PreferenceMapper.Candidate item, PreferenceMapper.Preference related,
                                      Map<String, String> courseNames) {
        return new CandidateView(item.id(), item.courseId(),
                item.courseId() == null ? null : courseNames.get(item.courseId()), item.category(), item.statement(),
                item.sourceText(), item.relation(), related == null ? null : view(related, courseNames), item.createdAt());
    }

    private static String currentOwner() {
        var user = CurrentUserContext.get();
        if (user == null) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        return user.id();
    }

    private static String id(String prefix) {
        return prefix + "_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }
}
