package com.teachingagent.course;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.teachingagent.ai.dto.AiSemesterPlanRequest;
import com.teachingagent.ai.dto.AiSemesterPlanResponse;
import com.teachingagent.ai.provider.AiProviderRouter;
import com.teachingagent.auth.security.CurrentUserContext;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.generation.dto.GenerationJobCreateRequest;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.project.dto.ProjectCreateRequest;
import com.teachingagent.project.dto.ProjectVO;
import com.teachingagent.project.service.ProjectService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

@Service
public class SemesterCourseService {

    private static final Logger log = LoggerFactory.getLogger(SemesterCourseService.class);
    private static final Duration TASK_EXPIRY = Duration.ofMinutes(10);
    /** Slides in a lesson deck when the teacher does not choose a number (20–30 with the ±20% check). */
    public static final int DEFAULT_PAGE_COUNT = 25;
    private static final Map<String, String> LAYOUT_OPTIONS = Map.of(
            "includeCover", "cover", "includeAgenda", "agenda",
            "includeSummary", "summary", "includeExercises", "exercise");

    private enum Status {
        PARSING, PARSE_FAILED, REVIEW, DRAFTING, DRAFT_FAILED, READY
    }

    public record CourseDetail(String id, String name, String semester, String sourceName, String sourceText,
                               JsonNode goals, String status, String taskId, String errorMessage, List<WeekSummary> weeks,
                               String libraryProjectId) {}
    public record WeekSummary(int week, String topic, String projectId, boolean edited) {}
    public record LessonOutline(String courseId, String courseName, int week, String topic,
                                JsonNode outline, int revision) {}

    private final SemesterCourseMapper mapper;
    private final SemesterOutlinePlan plan;
    private final AiProviderRouter ai;
    private final ProjectService projects;
    private final TimeProvider clock;
    private final ObjectMapper json;
    private final Executor executor;
    private final TransactionTemplate taskTransaction;
    private final boolean generationDisabled;

    public SemesterCourseService(SemesterCourseMapper mapper, SemesterOutlinePlan plan, AiProviderRouter ai,
                                 ProjectService projects, TimeProvider clock, ObjectMapper json,
                                 @Qualifier("generationJobTaskExecutor") Executor executor,
                                 PlatformTransactionManager transactions,
                                 @Value("${app.generation.create-disabled:false}") boolean generationDisabled) {
        this.mapper = mapper;
        this.plan = plan;
        this.ai = ai;
        this.projects = projects;
        this.clock = clock;
        this.json = json;
        this.executor = executor;
        this.taskTransaction = new TransactionTemplate(transactions);
        this.taskTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.generationDisabled = generationDisabled;
    }

    public List<SemesterCourseMapper.Summary> list() {
        return mapper.list(currentOwner());
    }

    public CourseDetail get(String id) {
        return detail(owned(id));
    }

    @Transactional
    public CourseDetail create(String name, String semester, SemesterGoalImport source) {
        requireGenerationEnabled();
        String owner = currentOwner();
        var course = new SemesterCourseMapper.Course(id("course"), owner, name.strip(), semester.strip(),
                source.name(), source.text(), null, Status.PARSING.name(), id("task"), null, clock.now(), null);
        try {
            mapper.insert(course);
        } catch (DuplicateKeyException ex) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "A course with this name already exists in this semester.");
        }
        dispatchAfterCommit(course, course.taskId(), true);
        return detail(course);
    }

    @Transactional
    public CourseDetail retryImport(String id) {
        return start(id, true);
    }

    @Transactional
    public CourseDetail draftOutlines(String id) {
        return start(id, false);
    }

    private CourseDetail start(String id, boolean parse) {
        var course = lockOwned(id);
        Status status = status(course);
        if (parse ? status != Status.PARSE_FAILED : status != Status.REVIEW && status != Status.DRAFT_FAILED) {
            return detail(course);
        }
        requireGenerationEnabled();
        String taskId = id("task");
        mapper.begin(id, (parse ? Status.PARSING : Status.DRAFTING).name(), taskId, clock.now());
        dispatchAfterCommit(course, taskId, parse);
        return detail(mapper.find(id));
    }

    @Transactional
    public ProjectVO openWeek(String id, int number) {
        var course = lockOwned(id);
        var week = mapper.week(id, number);
        if (week == null) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "Generate the semester outlines before opening a lesson.");
        }
        if (week.projectId() != null) {
            try {
                return projects.get(week.projectId());
            } catch (AppException ex) {
                if (ex.getErrorCode() != ErrorCode.PROJECT_NOT_FOUND) {
                    throw ex;
                }
            }
        }
        String name = course.name() + " · " + course.semester() + " · Week " + number;
        int subjectLength = Math.min(64, course.name().codePointCount(0, course.name().length()));
        String subject = course.name().substring(0, course.name().offsetByCodePoints(0, subjectLength));
        ProjectVO project = projects.create(new ProjectCreateRequest(
                name, subject, null, course.semester(), week.topic(), null, List.of(), null, null));
        mapper.linkProject(id, number, project.id());
        return project;
    }

    /**
     * Opens the course library: a hidden project holding the materials every lesson of the course searches.
     * It is created on first use; materials are then uploaded and parsed through the usual project endpoints.
     */
    @Transactional
    public ProjectVO openLibrary(String id) {
        var course = lockOwned(id);
        if (course.libraryProjectId() != null) {
            try {
                return projects.get(course.libraryProjectId());
            } catch (AppException ex) {
                if (ex.getErrorCode() != ErrorCode.PROJECT_NOT_FOUND) {
                    throw ex;
                }
            }
        }
        String name = course.name() + " · " + course.semester() + " · Course library";
        int subjectLength = Math.min(64, course.name().codePointCount(0, course.name().length()));
        String subject = course.name().substring(0, course.name().offsetByCodePoints(0, subjectLength));
        ProjectVO project = projects.create(new ProjectCreateRequest(
                name, subject, null, course.semester(), null, null, List.of(), null, null));
        mapper.linkLibrary(id, project.id());
        return project;
    }

    public LessonOutline lessonOutline(String projectId) {
        projects.requireReadableProject(projectId);
        var week = mapper.findByProject(projectId);
        if (week == null) {
            return null;
        }
        var course = owned(week.courseId());
        return new LessonOutline(course.id(), course.name(), week.weekNo(), week.topic(),
                read(week.outlineJson()), week.outlineRevision());
    }

    /** Called within generation-job creation so the saved outline and job snapshot commit together. */
    public GenerationJobCreateRequest applyLessonOutline(String projectId, GenerationJobCreateRequest request) {
        var week = mapper.findByProject(projectId) == null ? null : mapper.lockByProject(projectId);
        JsonNode profile = request.contentProfile();
        if (week == null && !profile.has("lessonOutline") && !profile.has("lessonOutlineRevision")) {
            return request;
        }
        ObjectNode snapshot = objectCopy(profile);
        JsonNode outline = snapshot.remove("lessonOutline");
        JsonNode revision = snapshot.remove("lessonOutlineRevision");
        if (week == null) {
            return new GenerationJobCreateRequest(request.title(), request.outputType(), snapshot,
                    request.sourceSelection(), request.renderOptions());
        }
        if ((outline != null && revision == null) || (revision != null
                && (!revision.isIntegralNumber() || !revision.canConvertToInt()
                || revision.asInt() != week.outlineRevision()))) {
            throw new AppException(ErrorCode.STATUS_CONFLICT,
                    "This outline changed. Reload the lesson before generating slides.");
        }
        JsonNode saved = read(week.outlineJson());
        JsonNode approved = outline == null ? saved : plan.outline(outline);
        if (!approved.equals(saved)) {
            mapper.saveOutline(week.courseId(), week.weekNo(), approved.toString());
        }
        var course = mapper.find(week.courseId());
        ObjectNode courseContext = snapshot.putObject("courseContext");
        courseContext.put("name", course.name()).put("week", week.weekNo())
                .set("objectives", read(course.goalsJson()).path("objectives"));
        courseContext.put("previousTopic", mapper.topic(course.id(), week.weekNo() - 1));
        courseContext.put("nextTopic", mapper.topic(course.id(), week.weekNo() + 1));
        snapshot.set("lessonOutline", approved);

        ObjectNode options = objectCopy(request.renderOptions());
        JsonNode slides = approved.path("slides");
        // Key points expand into slides: the teacher's page count, else 25, never fewer than the key points.
        int requested = options.path("pageCount").asInt(0);
        options.put("pageCount", Math.max(slides.size(), requested > 0 ? requested : DEFAULT_PAGE_COUNT));
        LAYOUT_OPTIONS.forEach((option, layout) -> {
            boolean included = false;
            for (JsonNode slide : slides) {
                included |= layout.equals(slide.path("layout").asText());
            }
            options.put(option, included);
        });
        return new GenerationJobCreateRequest(request.title(), request.outputType(), snapshot,
                request.sourceSelection(), options);
    }

    private void dispatchAfterCommit(SemesterCourseMapper.Course course, String taskId, boolean parse) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    executor.execute(() -> run(course, taskId, parse));
                } catch (RejectedExecutionException ex) {
                    fail(course, taskId, parse, "The generation queue is busy. Try again shortly.");
                }
            }
        });
    }

    private void run(SemesterCourseMapper.Course course, String taskId, boolean parse) {
        if (!parse) {
            draftWeeks(course, taskId);
            return;
        }
        try {
            JsonNode goals = parse ? null : read(course.goalsJson());
            AiSemesterPlanResponse response = ai.generateSemesterPlan(new AiSemesterPlanRequest(
                    course.name(), course.semester(), course.sourceText(), goals, SemesterOutlinePlan.WEEK_COUNT));
            if (response == null || !response.success() || response.plan() == null || !response.plan().isObject()) {
                log.warn("Semester plan task {} returned {}", taskId, response == null ? "no response" : response.errorCode());
                fail(course, taskId, parse, "AI could not finish this task. Try again shortly.");
                return;
            }
            String goalsJson = parse ? plan.goals(response.plan()).toString() : null;
            List<SemesterCourseMapper.Week> weeks = parse ? List.of() : plan.weeks(course.id(), response.plan(), goals);
            taskTransaction.executeWithoutResult(ignored -> {
                var current = mapper.lockOwned(course.id(), course.ownerId());
                if (current != null && taskId.equals(current.taskId())
                        && current.status().equals((parse ? Status.PARSING : Status.DRAFTING).name())) {
                    weeks.forEach(mapper::insertWeek);
                    mapper.finish(course.id(), taskId, (parse ? Status.REVIEW : Status.READY).name(),
                            goalsJson, null, clock.now());
                }
            });
        } catch (RuntimeException ex) {
            log.warn("Semester plan task {} failed", taskId, ex);
            String message = ex instanceof AppException ? ex.getMessage() : "Could not finish this task. Try again shortly.";
            fail(course, taskId, parse, message);
        }
    }

    /** Batch sizes for weeks still missing after the first answer: halves, then quarters. */
    private static final int[] RETRY_BATCHES = {8, 4};

    /**
     * Drafts the weekly outlines. All 16 weeks are asked for at once; when the answer is cut off or some
     * weeks are unusable, the usable weeks are kept and only the missing ones are asked for again, in
     * batches of 8 and then 4, each batch seeing the weeks already drafted. Weeks drafted before a failure
     * are saved, so "Try again" only drafts the weeks still missing.
     */
    private void draftWeeks(SemesterCourseMapper.Course course, String taskId) {
        try {
            JsonNode goals = read(course.goalsJson());
            java.util.Map<Integer, SemesterCourseMapper.Week> done = new java.util.TreeMap<>();
            mapper.weeks(course.id()).forEach(week -> done.put(week.weekNo(), week));
            java.util.Set<Integer> saved = new java.util.HashSet<>(done.keySet());
            List<Integer> missing = missingWeeks(done);
            if (missing.size() == SemesterOutlinePlan.WEEK_COUNT) {
                done.putAll(draftBatch(course, goals, missing, null, null));
                missing = missingWeeks(done);
            }
            java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
            try {
                for (int size : RETRY_BATCHES) {
                    if (missing.isEmpty()) {
                        break;
                    }
                    log.info("Semester task {}: drafting missing weeks {} in batches of {}", taskId, missing, size);
                    JsonNode drafted = draftedSummary(done);
                    List<java.util.concurrent.CompletableFuture<java.util.Map<Integer, SemesterCourseMapper.Week>>> batches =
                            new java.util.ArrayList<>();
                    for (int from = 0; from < missing.size(); from += size) {
                        List<Integer> batch = List.copyOf(missing.subList(from, Math.min(missing.size(), from + size)));
                        batches.add(java.util.concurrent.CompletableFuture.supplyAsync(
                                () -> draftBatch(course, goals, batch, batch, drafted), pool));
                    }
                    batches.forEach(batch -> done.putAll(batch.join()));
                    missing = missingWeeks(done);
                }
            } finally {
                pool.shutdownNow();
            }
            List<Integer> stillMissing = missing;
            taskTransaction.executeWithoutResult(ignored -> {
                var current = mapper.lockOwned(course.id(), course.ownerId());
                if (current == null || !taskId.equals(current.taskId())
                        || !current.status().equals(Status.DRAFTING.name())) {
                    return;
                }
                done.values().stream().filter(week -> !saved.contains(week.weekNo())).forEach(mapper::insertWeek);
                if (stillMissing.isEmpty()) {
                    mapper.finish(course.id(), taskId, Status.READY.name(), null, null, clock.now());
                } else {
                    String message = "Drafted " + (SemesterOutlinePlan.WEEK_COUNT - stillMissing.size()) + " of the "
                            + SemesterOutlinePlan.WEEK_COUNT + " weeks; weeks " + stillMissing
                            + " could not be drafted. Try again to draft only those weeks.";
                    mapper.finish(course.id(), taskId, Status.DRAFT_FAILED.name(), null,
                            message.substring(0, Math.min(512, message.length())), clock.now());
                }
            });
        } catch (RuntimeException ex) {
            log.warn("Semester plan task {} failed", taskId, ex);
            fail(course, taskId, false, "Could not finish this task. Try again shortly.");
        }
    }

    /** One model call for some weeks; an unusable answer gives no weeks rather than an error. */
    private java.util.Map<Integer, SemesterCourseMapper.Week> draftBatch(SemesterCourseMapper.Course course,
                                                                       JsonNode goals, List<Integer> wanted,
                                                                       List<Integer> onlyWeeks, JsonNode drafted) {
        try {
            AiSemesterPlanResponse response = ai.generateSemesterPlan(new AiSemesterPlanRequest(
                    course.name(), course.semester(), course.sourceText(), goals, SemesterOutlinePlan.WEEK_COUNT,
                    onlyWeeks, drafted));
            if (response == null || !response.success() || response.plan() == null || !response.plan().isObject()) {
                log.warn("Semester weeks {} returned {}", wanted, response == null ? "no response" : response.errorCode());
                return java.util.Map.of();
            }
            return plan.usableWeeks(course.id(), response.plan(), goals, wanted);
        } catch (RuntimeException ex) {
            log.warn("Semester weeks {} failed: {}", wanted, ex.getMessage());
            return java.util.Map.of();
        }
    }

    private static List<Integer> missingWeeks(java.util.Map<Integer, SemesterCourseMapper.Week> done) {
        return java.util.stream.IntStream.rangeClosed(1, SemesterOutlinePlan.WEEK_COUNT)
                .filter(week -> !done.containsKey(week)).boxed().toList();
    }

    /** Weeks already drafted, as topic plus key point titles, for continuity in a follow-up call. */
    private JsonNode draftedSummary(java.util.Map<Integer, SemesterCourseMapper.Week> done) {
        var weeks = json.createArrayNode();
        done.values().forEach(week -> {
            ObjectNode item = weeks.addObject().put("week", week.weekNo()).put("topic", week.topic());
            var titles = item.putArray("keyPoints");
            JsonNode outline = read(week.outlineJson());
            if (outline != null) {
                outline.path("slides").forEach(slide -> titles.add(slide.path("title").asText("")));
            }
        });
        return weeks;
    }

    private void fail(SemesterCourseMapper.Course course, String taskId, boolean parse, String message) {
        taskTransaction.executeWithoutResult(ignored -> mapper.finish(course.id(), taskId,
                (parse ? Status.PARSE_FAILED : Status.DRAFT_FAILED).name(), null,
                message.substring(0, Math.min(512, message.length())), clock.now()));
    }

    private Status status(SemesterCourseMapper.Course course) {
        Status status = Status.valueOf(course.status());
        if (course.updatedAt().plus(TASK_EXPIRY).isBefore(clock.now())) {
            return switch (status) {
                case PARSING -> Status.PARSE_FAILED;
                case DRAFTING -> Status.DRAFT_FAILED;
                default -> status;
            };
        }
        return status;
    }

    private CourseDetail detail(SemesterCourseMapper.Course course) {
        Status status = status(course);
        List<WeekSummary> weeks = status == Status.READY ? mapper.weeks(course.id()).stream()
                .map(week -> new WeekSummary(week.weekNo(), week.topic(), week.projectId(), week.outlineRevision() > 1))
                .toList() : List.of();
        String message = status.name().equals(course.status()) ? course.errorMessage() : "The task was interrupted. Try again.";
        return new CourseDetail(course.id(), course.name(), course.semester(), course.sourceName(), course.sourceText(),
                read(course.goalsJson()), status.name(), course.taskId(), message, weeks, course.libraryProjectId());
    }

    private SemesterCourseMapper.Course owned(String id) {
        var course = mapper.find(id);
        if (course == null || !course.ownerId().equals(currentOwner())) {
            throw new AppException(ErrorCode.SEMESTER_COURSE_NOT_FOUND);
        }
        return course;
    }

    private SemesterCourseMapper.Course lockOwned(String id) {
        var course = mapper.lockOwned(id, currentOwner());
        if (course == null) {
            throw new AppException(ErrorCode.SEMESTER_COURSE_NOT_FOUND);
        }
        return course;
    }

    private String currentOwner() {
        var user = CurrentUserContext.get();
        if (user == null) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        return user.id();
    }

    private void requireGenerationEnabled() {
        if (generationDisabled) {
            throw new AppException(ErrorCode.INSUFFICIENT_BALANCE, "New generation tasks are paused.");
        }
    }

    private JsonNode read(String value) {
        if (value == null) {
            return null;
        }
        try {
            return json.readTree(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Stored semester data is invalid", ex);
        }
    }

    private ObjectNode objectCopy(JsonNode value) {
        return value instanceof ObjectNode node ? node.deepCopy() : json.createObjectNode();
    }

    private String id(String prefix) {
        return prefix + "_" + UUID.randomUUID().toString().replace("-", "");
    }
}
