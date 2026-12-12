package com.teachingagent.course;

import com.teachingagent.common.api.ApiResponse;
import com.teachingagent.common.trace.TraceIdContext;
import com.teachingagent.project.dto.ProjectVO;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@Validated
class SemesterCourseController {

    private final SemesterCourseService courses;

    SemesterCourseController(SemesterCourseService courses) {
        this.courses = courses;
    }

    @GetMapping("/courses")
    ApiResponse<List<SemesterCourseMapper.Summary>> list() {
        return response(courses.list());
    }

    @PostMapping(value = "/courses", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<SemesterCourseService.CourseDetail> create(
            @RequestParam @NotBlank @Size(max = 180) String name,
            @RequestParam @NotBlank @Size(max = 60) String semester,
            @RequestParam(required = false) String text,
            @RequestParam(required = false) MultipartFile file) {
        return response(courses.create(name, semester, SemesterGoalImport.read(text, file)));
    }

    @GetMapping("/courses/{courseId}")
    ApiResponse<SemesterCourseService.CourseDetail> get(@PathVariable String courseId) {
        return response(courses.get(courseId));
    }

    @PostMapping("/courses/{courseId}/goal-jobs")
    ApiResponse<SemesterCourseService.CourseDetail> retryImport(@PathVariable String courseId) {
        return response(courses.retryImport(courseId));
    }

    @PostMapping("/courses/{courseId}/outline-jobs")
    ApiResponse<SemesterCourseService.CourseDetail> draftOutlines(@PathVariable String courseId) {
        return response(courses.draftOutlines(courseId));
    }

    @PostMapping("/courses/{courseId}/weeks/{week}/lesson")
    ApiResponse<ProjectVO> openWeek(@PathVariable String courseId,
                                    @PathVariable @Min(1) @Max(SemesterOutlinePlan.WEEK_COUNT) int week) {
        return response(courses.openWeek(courseId, week));
    }

    @PostMapping("/courses/{courseId}/library")
    ApiResponse<ProjectVO> openLibrary(@PathVariable String courseId) {
        return response(courses.openLibrary(courseId));
    }

    @GetMapping("/projects/{projectId}/lesson-outline")
    ApiResponse<SemesterCourseService.LessonOutline> lessonOutline(@PathVariable String projectId) {
        return response(courses.lessonOutline(projectId));
    }

    private <T> ApiResponse<T> response(T value) {
        return ApiResponse.success(TraceIdContext.get(), value);
    }
}
