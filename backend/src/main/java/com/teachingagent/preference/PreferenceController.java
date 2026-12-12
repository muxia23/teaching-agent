package com.teachingagent.preference;

import com.teachingagent.common.api.ApiResponse;
import com.teachingagent.common.trace.TraceIdContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
class PreferenceController {

    record SignalRequest(@NotBlank String projectId, @NotBlank @Size(max = 4000) String text, @NotBlank String source) {}
    record ResolveRequest(@NotBlank String action) {}
    record UpdateRequest(@NotBlank @Size(max = PreferenceService.MAX_STATEMENT) String statement, boolean active) {}

    private final PreferenceService preferences;

    PreferenceController(PreferenceService preferences) {
        this.preferences = preferences;
    }

    @GetMapping("/preferences")
    ApiResponse<PreferenceService.Overview> overview() {
        return response(preferences.overview());
    }

    /** What the teacher just wrote; returns the suggestion to show now, or null data. */
    @PostMapping("/preferences/signals")
    ApiResponse<PreferenceService.CandidateView> signal(@Valid @RequestBody SignalRequest request) {
        return response(preferences.signal(request.projectId(), request.text(), request.source()));
    }

    @PostMapping("/preference-candidates/{candidateId}/resolve")
    ApiResponse<PreferenceService.Overview> resolve(@PathVariable String candidateId,
                                                    @Valid @RequestBody ResolveRequest request) {
        return response(preferences.resolve(candidateId, request.action()));
    }

    @PutMapping("/preferences/{preferenceId}")
    ApiResponse<PreferenceService.Overview> update(@PathVariable String preferenceId,
                                                   @Valid @RequestBody UpdateRequest request) {
        return response(preferences.update(preferenceId, request.statement(), request.active()));
    }

    @DeleteMapping("/preferences/{preferenceId}")
    ApiResponse<PreferenceService.Overview> delete(@PathVariable String preferenceId) {
        return response(preferences.delete(preferenceId));
    }

    private <T> ApiResponse<T> response(T value) {
        return ApiResponse.success(TraceIdContext.get(), value);
    }
}
