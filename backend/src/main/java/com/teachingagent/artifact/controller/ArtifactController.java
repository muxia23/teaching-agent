package com.teachingagent.artifact.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.teachingagent.artifact.dto.ArtifactVO;
import com.teachingagent.artifact.dto.DeckCandidatesVO;
import com.teachingagent.artifact.dto.DeckDraftVO;
import com.teachingagent.artifact.dto.DeckSettingsVO;
import com.teachingagent.artifact.dto.DeckRevisionRequest;
import com.teachingagent.artifact.dto.DeckRevisionVO;
import com.teachingagent.artifact.dto.PrimaryArtifactVO;
import com.teachingagent.artifact.dto.RevisionRequest;
import com.teachingagent.artifact.dto.VersionPreferenceRequest;
import com.teachingagent.artifact.dto.VersionPreferenceVO;
import com.teachingagent.artifact.service.ArtifactPreferenceService;
import com.teachingagent.artifact.service.ArtifactRevisionService;
import com.teachingagent.artifact.service.ArtifactService;
import com.teachingagent.artifact.service.DeckDraftService;
import com.teachingagent.artifact.service.DeckSettingsService;
import com.teachingagent.artifact.service.DeckRevisionService;
import com.teachingagent.common.api.ApiResponse;
import com.teachingagent.common.pagination.PageResult;
import com.teachingagent.common.trace.TraceIdContext;
import com.teachingagent.material.dto.AccessLinkVO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@Validated
public class ArtifactController {

    private final ArtifactService artifactService;
    private final ArtifactRevisionService artifactRevisionService;
    private final ArtifactPreferenceService artifactPreferenceService;
    private final DeckRevisionService deckRevisionService;
    private final DeckDraftService deckDraftService;
    private final DeckSettingsService deckSettingsService;

    public ArtifactController(ArtifactService artifactService,
                              ArtifactRevisionService artifactRevisionService,
                              ArtifactPreferenceService artifactPreferenceService,
                              DeckRevisionService deckRevisionService,
                              DeckDraftService deckDraftService,
                              DeckSettingsService deckSettingsService) {
        this.artifactService = artifactService;
        this.artifactRevisionService = artifactRevisionService;
        this.artifactPreferenceService = artifactPreferenceService;
        this.deckRevisionService = deckRevisionService;
        this.deckDraftService = deckDraftService;
        this.deckSettingsService = deckSettingsService;
    }

    @GetMapping("/projects/{projectId}/version-preferences")
    public ApiResponse<List<VersionPreferenceVO>> listVersionPreferences(@PathVariable String projectId) {
        return ApiResponse.success(TraceIdContext.get(), artifactPreferenceService.list(projectId));
    }

    @PutMapping("/projects/{projectId}/version-preferences")
    public ApiResponse<VersionPreferenceVO> saveVersionPreference(@PathVariable String projectId,
                                                                  @Valid @RequestBody VersionPreferenceRequest request) {
        return ApiResponse.success(TraceIdContext.get(), artifactPreferenceService.save(projectId, request));
    }

    @PostMapping("/projects/{projectId}/deck-revisions")
    public ApiResponse<DeckRevisionVO> reviseDeck(@PathVariable String projectId,
                                                  @Valid @RequestBody DeckRevisionRequest request) {
        return ApiResponse.success(TraceIdContext.get(), deckRevisionService.revise(projectId, request));
    }

    @GetMapping("/projects/{projectId}/deck-draft")
    public ApiResponse<DeckDraftVO> getDeckDraft(@PathVariable String projectId) {
        return ApiResponse.success(TraceIdContext.get(), deckDraftService.get(projectId));
    }

    @PostMapping("/projects/{projectId}/deck-draft/changes")
    public ApiResponse<DeckDraftVO> changeDeckDraft(@PathVariable String projectId,
                                                    @Valid @RequestBody DeckRevisionRequest request) {
        return ApiResponse.success(TraceIdContext.get(), deckDraftService.apply(projectId, request));
    }

    /** Versions of one slide for an Ask AI request, for the teacher to choose from; nothing is changed yet. */
    @PostMapping("/projects/{projectId}/deck-candidates")
    public ApiResponse<DeckCandidatesVO> deckCandidates(@PathVariable String projectId,
                                                        @Valid @RequestBody DeckRevisionRequest request) {
        return ApiResponse.success(TraceIdContext.get(), deckDraftService.candidates(projectId, request));
    }

    @PostMapping("/projects/{projectId}/deck-draft/undo")
    public ApiResponse<DeckDraftVO> undoDeckDraft(@PathVariable String projectId) {
        return ApiResponse.success(TraceIdContext.get(), deckDraftService.undo(projectId));
    }

    @PostMapping("/projects/{projectId}/deck-draft/redo")
    public ApiResponse<DeckDraftVO> redoDeckDraft(@PathVariable String projectId) {
        return ApiResponse.success(TraceIdContext.get(), deckDraftService.redo(projectId));
    }

    @GetMapping("/projects/{projectId}/deck-settings")
    public ApiResponse<DeckSettingsVO> getDeckSettings(@PathVariable String projectId) {
        return ApiResponse.success(TraceIdContext.get(), deckSettingsService.get(projectId));
    }

    @PutMapping("/projects/{projectId}/deck-settings")
    public ApiResponse<DeckSettingsVO> saveDeckSettings(@PathVariable String projectId,
                                                        @Valid @RequestBody DeckSettingsVO settings) {
        return ApiResponse.success(TraceIdContext.get(), deckSettingsService.save(projectId, settings));
    }

    @PostMapping("/projects/{projectId}/deck-draft/save")
    public ApiResponse<DeckRevisionVO> saveDeckDraft(@PathVariable String projectId) {
        return ApiResponse.success(TraceIdContext.get(), deckDraftService.save(projectId));
    }

    @DeleteMapping("/projects/{projectId}/deck-draft")
    public ApiResponse<Void> discardDeckDraft(@PathVariable String projectId) {
        deckDraftService.discard(projectId);
        return ApiResponse.success(TraceIdContext.get(), null);
    }

    @GetMapping("/artifacts/{artifactId}/deck")
    public ApiResponse<JsonNode> getDeck(@PathVariable String artifactId) {
        return ApiResponse.success(TraceIdContext.get(), deckRevisionService.getDeck(artifactId));
    }

    @PostMapping("/projects/{projectId}/revisions")
    public ApiResponse<List<ArtifactVO>> revise(@PathVariable String projectId,
                                                @Valid @RequestBody RevisionRequest request) {
        return ApiResponse.success(TraceIdContext.get(), artifactRevisionService.revise(projectId, request));
    }
    //查询任务产物列表
    @GetMapping("/projects/{projectId}/artifacts")
    public ApiResponse<PageResult<ArtifactVO>> listProjectArtifacts(@PathVariable String projectId,
                                                                    @RequestParam(defaultValue = "1") @Min(1) int page,
                                                                    @RequestParam(defaultValue = "10") @Min(1) @Max(100) int pageSize,
                                                                    @RequestParam(defaultValue = "DESC") String sortDirection,
                                                                    @RequestParam(required = false) String artifactType,
                                                                    @RequestParam(required = false) String generationJobId) {
        return ApiResponse.success(TraceIdContext.get(),
                artifactService.listByProject(projectId, page, pageSize, sortDirection, artifactType, generationJobId));
    }
    //分页查询项目产物
    @GetMapping("/generation-jobs/{generationJobId}/artifacts")
    public ApiResponse<PageResult<ArtifactVO>> listGenerationJobArtifacts(@PathVariable String generationJobId,
                                                                           @RequestParam(defaultValue = "1") @Min(1) int page,
                                                                           @RequestParam(defaultValue = "10") @Min(1) @Max(100) int pageSize) {
        return ApiResponse.success(TraceIdContext.get(), artifactService.listByGenerationJob(generationJobId, page, pageSize));
    }
    //查询产物详情
    @GetMapping("/artifacts/{artifactId}")
    public ApiResponse<ArtifactVO> getArtifact(@PathVariable String artifactId) {
        return ApiResponse.success(TraceIdContext.get(), artifactService.get(artifactId));
    }
    //获取产物访问链接
    @GetMapping("/artifacts/{artifactId}/access-link")
    public ApiResponse<AccessLinkVO> getArtifactAccessLink(@PathVariable String artifactId) {
        return ApiResponse.success(TraceIdContext.get(), artifactService.getAccessLink(artifactId));
    }

    @GetMapping("/artifacts/{artifactId}/content")
    public ResponseEntity<ByteArrayResource> getArtifactContent(@PathVariable String artifactId) {
        var artifact = artifactService.loadContent(artifactId);
        return buildBinaryResponse(artifact.fileName(), artifact.mimeType(), artifact.content(), false);
    }

    @GetMapping("/generation-jobs/{generationJobId}/primary-artifact")
    public ApiResponse<PrimaryArtifactVO> getPrimaryArtifact(@PathVariable String generationJobId) {
        return ApiResponse.success(TraceIdContext.get(), artifactService.getPrimaryArtifact(generationJobId));
    }

    @GetMapping("/generation-jobs/{generationJobId}/primary-artifact/access-link")
    public ApiResponse<AccessLinkVO> getPrimaryArtifactAccessLink(@PathVariable String generationJobId) {
        return ApiResponse.success(TraceIdContext.get(), artifactService.getPrimaryArtifactAccessLink(generationJobId));
    }

    @GetMapping("/generation-jobs/{generationJobId}/primary-artifact/download")
    public ResponseEntity<ByteArrayResource> downloadPrimaryArtifact(@PathVariable String generationJobId) {
        var artifact = artifactService.downloadPrimaryArtifact(generationJobId);
        return buildBinaryResponse(artifact.fileName(), artifact.mimeType(), artifact.content(), true);
    }

    private ResponseEntity<ByteArrayResource> buildBinaryResponse(String fileName,
                                                                  String mimeType,
                                                                  byte[] content,
                                                                  boolean attachment) {
        MediaType mediaType = MediaType.APPLICATION_OCTET_STREAM;
        if (mimeType != null && !mimeType.isBlank()) {
            mediaType = MediaType.parseMediaType(mimeType);
        }
        ContentDisposition disposition = attachment
                ? ContentDisposition.attachment().filename(fileName, StandardCharsets.UTF_8).build()
                : ContentDisposition.inline().filename(fileName, StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(mediaType)
                .contentLength(content.length)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(new ByteArrayResource(content));
    }
}
