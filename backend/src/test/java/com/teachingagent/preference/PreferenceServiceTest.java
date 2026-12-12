package com.teachingagent.preference;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.course.SemesterCourseMapper;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.project.service.ProjectService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class PreferenceServiceTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-04T10:00:00Z");
    private PreferenceMapper mapper;
    private PreferenceService service;
    private final PreferenceMapper.Preference saved = new PreferenceMapper.Preference("pref_1", "u1", null,
            "density", "At most four bullets.", "four max", true, 1, NOW, NOW);
    private final PreferenceMapper.Candidate watching = new PreferenceMapper.Candidate("cand_1", "u1", null, "p1",
            "examples", "Open with a real-world example.", "start with an example", "NEW", null, "WATCHING", NOW, null);

    @BeforeEach
    void setUp() {
        mapper = Mockito.mock(PreferenceMapper.class);
        TimeProvider clock = Mockito.mock(TimeProvider.class);
        Mockito.when(clock.now()).thenReturn(NOW);
        service = new PreferenceService(mapper, Mockito.mock(PreferenceJudge.class),
                Mockito.mock(SemesterCourseMapper.class), Mockito.mock(ProjectService.class), clock, new ObjectMapper());
    }

    private PreferenceService.CandidateView apply(PreferenceJudge.Verdict verdict) {
        return service.apply(verdict, "u1", "course_1", "p1", "teacher words", List.of(saved), List.of(watching), Map.of());
    }

    private static PreferenceJudge.Verdict verdict(String relation, String relatedId, String confidence) {
        return new PreferenceJudge.Verdict(true, true, confidence, "density", "Use short slides.", relation, relatedId);
    }

    @Test
    void oneOffRequestsAndMissingVerdictsAreIgnored() {
        assertThat(service.apply(null, "u1", null, "p1", "x", List.of(), List.of(), Map.of())).isNull();
        assertThat(apply(new PreferenceJudge.Verdict(true, false, "high", "density", "Fix slide 3.", "NEW", null))).isNull();
        assertThat(apply(new PreferenceJudge.Verdict(false, true, "high", "density", "x", "NEW", null))).isNull();
        verify(mapper, never()).insertCandidate(any());
    }

    @Test
    void aNewPreferenceIsShownWithItsCourse() {
        var shown = apply(verdict("NEW", null, "high"));
        var row = ArgumentCaptor.forClass(PreferenceMapper.Candidate.class);
        verify(mapper).insertCandidate(row.capture());
        assertThat(row.getValue().status()).isEqualTo("PENDING");
        assertThat(row.getValue().courseId()).isEqualTo("course_1");
        assertThat(shown.relation()).isEqualTo("NEW");
    }

    @Test
    void anUnsurePreferenceWaitsForASecondTime() {
        assertThat(apply(verdict("NEW", null, "low"))).isNull();
        var row = ArgumentCaptor.forClass(PreferenceMapper.Candidate.class);
        verify(mapper).insertCandidate(row.capture());
        assertThat(row.getValue().status()).isEqualTo("WATCHING");

        var shown = apply(verdict("DUPLICATE", "cand_1", "low"));
        verify(mapper).setCandidateStatus("cand_1", "u1", "PENDING", null);
        assertThat(shown.id()).isEqualTo("cand_1");
    }

    @Test
    void aRepeatedSavedPreferenceIsCountedNotShown() {
        assertThat(apply(verdict("DUPLICATE", "pref_1", "high"))).isNull();
        verify(mapper).addHit("pref_1", "u1");
        verify(mapper, never()).insertCandidate(any());
    }

    @Test
    void aConflictPointsAtTheSavedPreference() {
        var shown = apply(verdict("CONFLICT", "pref_1", "high"));
        assertThat(shown.relation()).isEqualTo("CONFLICT");
        assertThat(shown.related().id()).isEqualTo("pref_1");
    }

    @Test
    void unknownIdsAndBadFieldsFallBackToNew() {
        var shown = apply(new PreferenceJudge.Verdict(true, true, "high", "colour", "x".repeat(400), "CONFLICT", "pref_9"));
        assertThat(shown.relation()).isEqualTo("NEW");
        assertThat(shown.related()).isNull();
        assertThat(shown.category()).isEqualTo("other");
        assertThat(shown.statement()).hasSize(PreferenceService.MAX_STATEMENT);
        // A conflict with a waiting candidate is not a conflict with a saved preference.
        assertThat(apply(verdict("CONFLICT", "cand_1", "high")).relation()).isEqualTo("NEW");
        assertThat(apply(verdict("DUPLICATE", "cand_9", "high")).relation()).isEqualTo("NEW");
    }

    @Test
    void parsesTheModelReply() {
        ObjectMapper json = new ObjectMapper();
        var verdict = ModelPreferenceJudge.parse(json, """
                ```json
                {"isPreference": true, "lasting": true, "confidence": "high", "category": "examples",
                 "statement": "Open each topic with an example.", "relation": "NEW", "relatedId": null}
                ```""");
        assertThat(verdict.statement()).isEqualTo("Open each topic with an example.");
        assertThat(verdict.relatedId()).isNull();
        assertThat(ModelPreferenceJudge.parse(json, "no idea")).isNull();
        assertThat(ModelPreferenceJudge.parse(json, "{broken")).isNull();
    }
}
