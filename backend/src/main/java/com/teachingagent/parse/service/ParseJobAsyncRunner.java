package com.teachingagent.parse.service;

import com.teachingagent.fragment.service.FragmentPersistenceService;
import com.teachingagent.infra.adapter.ParseEngineAdapter;
import com.teachingagent.infra.cache.ParseJobStateStore;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.material.entity.MaterialEntity;
import com.teachingagent.material.enums.MaterialParseStatus;
import com.teachingagent.material.repository.MaterialRepository;
import com.teachingagent.parse.entity.ParseJobEntity;
import com.teachingagent.parse.enums.ParseJobStatus;
import com.teachingagent.parse.repository.ParseJobRepository;
import com.teachingagent.project.service.ProjectMetricsSyncService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;

@Component
public class ParseJobAsyncRunner {

    private final ParseJobRepository parseJobRepository;
    private final MaterialRepository materialRepository;
    private final FragmentPersistenceService fragmentPersistenceService;
    private final ParseJobStateStore parseJobStateStore;
    private final ParseEngineAdapter parseEngineAdapter;
    private final ProjectMetricsSyncService projectMetricsSyncService;
    private final TimeProvider timeProvider;
    private final boolean demoFallbackEnabled;
    private final long demoFallbackDelayMs;

    public ParseJobAsyncRunner(ParseJobRepository parseJobRepository,
                               MaterialRepository materialRepository,
                               FragmentPersistenceService fragmentPersistenceService,
                               ParseJobStateStore parseJobStateStore,
                               ParseEngineAdapter parseEngineAdapter,
                               ProjectMetricsSyncService projectMetricsSyncService,
                               TimeProvider timeProvider,
                               @Value("${app.parse.demo-fallback-enabled:false}") boolean demoFallbackEnabled,
                               @Value("${app.parse.demo-fallback-delay-ms:1500}") long demoFallbackDelayMs) {
        this.parseJobRepository = parseJobRepository;
        this.materialRepository = materialRepository;
        this.fragmentPersistenceService = fragmentPersistenceService;
        this.parseJobStateStore = parseJobStateStore;
        this.parseEngineAdapter = parseEngineAdapter;
        this.projectMetricsSyncService = projectMetricsSyncService;
        this.timeProvider = timeProvider;
        this.demoFallbackEnabled = demoFallbackEnabled;
        this.demoFallbackDelayMs = demoFallbackDelayMs;
    }

    @Async("parseJobTaskExecutor")
    public void runJob(String parseJobId, List<MaterialEntity> materials, boolean mockFail) {
        if (!markRunning(parseJobId)) {
            return;
        }
        ParseEngineAdapter.ParseExecutionResult result;
        try {
            Thread.sleep(250);
            ParseJobEntity running = parseJobRepository.findById(parseJobId).orElse(null);
            if (running == null) {
                return;
            }
            // 为解析核心逻辑增加 120 秒超时防护，避免 PDFBox/Tika 死锁导致线程永久阻塞
            ParseJobEntity finalRunning = running;
            result = CompletableFuture.supplyAsync(() -> parseEngineAdapter.parse(
                    new ParseEngineAdapter.ParseExecutionRequest(
                            parseJobId,
                            finalRunning.getProjectId(),
                            finalRunning.getParseMode(),
                            materials,
                            mockFail
                    )
            )).orTimeout(120, TimeUnit.SECONDS).join();

            if (result.success()) {
                int persistedCount = fragmentPersistenceService.persistForParseJob(running, materials, result.fragments());
                if (persistedCount == 0 && result.outputs().isEmpty()) {
                    handleFailure(parseJobId, materials, "No text could be read from this material. If it is a scanned document or an image, text recognition (OCR) has to be set up on the server.", result);
                } else {
                    markSucceeded(parseJobId, materials, result);
                }
            } else {
                handleFailure(parseJobId, materials, result.errorMessage(), result);
            }
        } catch (CompletionException ex) {
            if (ex.getCause() instanceof TimeoutException) {
                handleFailure(parseJobId, materials, "资料解析超时（超过120秒），请检查文件大小或格式", null);
            } else {
                handleFailure(parseJobId, materials, ex.getMessage(), null);
            }
        } catch (Exception ex) {
            handleFailure(parseJobId, materials, ex.getMessage(), null);
        }
    }

    @Transactional
    protected boolean markRunning(String parseJobId) {
        ParseJobEntity entity = loadJobWithRetry(parseJobId);
        if (entity == null) {
            return false;
        }
        if (ParseJobStatus.CANCELED.name().equals(entity.getStatus())) {
            return false;
        }
        entity.setStatus(ParseJobStatus.RUNNING.name());
        entity.setProgress(20);
        entity.setStage("RUNNING");
        entity.setStartedAt(timeProvider.now());
        entity.setUpdatedAt(timeProvider.now());
        parseJobRepository.update(entity);
        parseJobStateStore.saveStage(parseJobId, entity.getStage());
        updateMaterialParseStatus(entity, MaterialParseStatus.PARSING.name(), parseJobId);
        return true;
    }

    private ParseJobEntity loadJobWithRetry(String parseJobId) {
        for (int i = 0; i < 6; i++) {
            ParseJobEntity entity = parseJobRepository.findById(parseJobId).orElse(null);
            if (entity != null) {
                return entity;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return null;
    }

    @Transactional
    protected void markSucceeded(String parseJobId, List<MaterialEntity> materials, ParseEngineAdapter.ParseExecutionResult result) {
        ParseJobEntity entity = parseJobRepository.findById(parseJobId).orElse(null);
        if (entity == null) {
            return;
        }
        if (ParseJobStatus.CANCELED.name().equals(entity.getStatus())) {
            return;
        }
        entity.setStatus(ParseJobStatus.SUCCEEDED.name());
        entity.setProgress(100);
        entity.setStage("SUCCEEDED");
        entity.setFinishedAt(timeProvider.now());
        entity.setSucceededMaterials(result.succeededMaterials());
        entity.setFailedMaterials(result.failedMaterials());
        entity.setTotalFragments(result.totalFragments());
        entity.setTotalCharacters(result.totalCharacters());
        entity.setResultSummary(result.summaryText());
        entity.setErrorMessage(null);
        entity.setUpdatedAt(timeProvider.now());
        parseJobRepository.update(entity);
        parseJobStateStore.saveStage(parseJobId, entity.getStage());
        Map<String, Integer> durationByMaterialId = result.outputs().stream()
                .filter(output -> output.materialId() != null && output.durationSeconds() != null)
                .collect(Collectors.toMap(
                        ParseEngineAdapter.ParseOutput::materialId,
                        ParseEngineAdapter.ParseOutput::durationSeconds,
                        (left, right) -> Objects.requireNonNullElse(right, left)
                ));

        for (MaterialEntity material : materials) {
            MaterialEntity patch = new MaterialEntity();
            patch.setId(material.getId());
            patch.setParseStatus(MaterialParseStatus.PARSED.name());
            patch.setLatestParseJobId(parseJobId);
            patch.setLatestParsedAt(timeProvider.now());
            patch.setDurationSeconds(durationByMaterialId.get(material.getId()));
            patch.setUpdatedAt(timeProvider.now());
            materialRepository.update(patch);
        }
        projectMetricsSyncService.refresh(entity.getProjectId());
    }

    @Transactional
    protected void markFailed(String parseJobId, List<MaterialEntity> materials, String errorMessage, ParseEngineAdapter.ParseExecutionResult result) {
        ParseJobEntity entity = parseJobRepository.findById(parseJobId).orElse(null);
        if (entity == null) {
            return;
        }
        if (ParseJobStatus.CANCELED.name().equals(entity.getStatus())) {
            return;
        }
        entity.setStatus(ParseJobStatus.FAILED.name());
        entity.setProgress(100);
        entity.setStage("FAILED");
        entity.setFinishedAt(timeProvider.now());
        entity.setErrorMessage(errorMessage == null ? "unknown error" : errorMessage);
        entity.setSucceededMaterials(result == null ? 0 : result.succeededMaterials());
        entity.setFailedMaterials(result == null ? materials.size() : result.failedMaterials());
        entity.setTotalFragments(result == null ? 0 : result.totalFragments());
        entity.setTotalCharacters(result == null ? 0 : result.totalCharacters());
        entity.setResultSummary(result == null ? "mock-failed" : result.summaryText());
        entity.setUpdatedAt(timeProvider.now());
        parseJobRepository.update(entity);
        parseJobStateStore.saveStage(parseJobId, entity.getStage());
        fragmentPersistenceService.clearByParseJobId(parseJobId);

        for (MaterialEntity material : materials) {
            MaterialEntity patch = new MaterialEntity();
            patch.setId(material.getId());
            patch.setParseStatus(MaterialParseStatus.FAILED.name());
            patch.setUpdatedAt(timeProvider.now());
            materialRepository.update(patch);
        }
        projectMetricsSyncService.refresh(entity.getProjectId());
    }

    private void handleFailure(String parseJobId, List<MaterialEntity> materials, String errorMessage,
                               ParseEngineAdapter.ParseExecutionResult result) {
        if (!demoFallbackEnabled || !applyDemoFallback(parseJobId, materials, errorMessage)) {
            markFailed(parseJobId, materials, errorMessage, result);
        }
    }

    private boolean applyDemoFallback(String parseJobId, List<MaterialEntity> materials, String errorMessage) {
        if (demoFallbackDelayMs > 0) {
            try {
                Thread.sleep(demoFallbackDelayMs);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        ParseJobEntity entity = parseJobRepository.findById(parseJobId).orElse(null);
        if (entity == null || ParseJobStatus.CANCELED.name().equals(entity.getStatus())) {
            return false;
        }

        ParseEngineAdapter.ParseExecutionResult fallbackResult = buildDemoFallbackResult(materials, errorMessage);
        int persistedCount = fragmentPersistenceService.persistForParseJob(entity, materials, fallbackResult.fragments());
        if (persistedCount == 0 && fallbackResult.outputs().isEmpty()) {
            return false;
        }
        markSucceeded(parseJobId, materials, fallbackResult);
        return true;
    }

    private ParseEngineAdapter.ParseExecutionResult buildDemoFallbackResult(List<MaterialEntity> materials,
                                                                           String errorMessage) {
        List<ParseEngineAdapter.ParsedFragment> fragments = new ArrayList<>();
        int totalCharacters = 0;
        int sequenceNo = 1;
        for (MaterialEntity material : materials) {
            String materialTitle = materialTitle(material);
            String sourceType = normalizeSourceType(material);
            for (int index = 1; index <= 3; index++) {
                String content = switch (index) {
                    case 1 -> "[" + materialTitle + "] 已完成演示解析接入，系统已抽取核心概念与教学目标。";
                    case 2 -> "[" + materialTitle + "] 已整理课堂讲解重点、案例线索与互动提问建议。";
                    default -> "[" + materialTitle + "] 已补齐可用于生成的扩展内容，支持继续生成课件。";
                };
                fragments.add(new ParseEngineAdapter.ParsedFragment(
                        material.getId(),
                        sourceType,
                        fragmentTypeFor(sourceType),
                        sequenceNo++,
                        content,
                        content.length() <= 32 ? content : content.substring(0, 32),
                        anchorJsonFor(sourceType, index),
                        Math.max(1, content.length() / 2)
                ));
                totalCharacters += content.length();
            }
        }

        String normalizedError = errorMessage == null || errorMessage.isBlank()
                ? "unknown"
                : errorMessage.length() <= 80 ? errorMessage : errorMessage.substring(0, 80);
        return new ParseEngineAdapter.ParseExecutionResult(
                true,
                null,
                fragments.size(),
                totalCharacters,
                materials.size(),
                0,
                "demo-fallback:" + normalizedError,
                List.of(),
                fragments
        );
    }

    private void updateMaterialParseStatus(ParseJobEntity entity, String parseStatus, String latestParseJobId) {
        String materialIds = entity.getMaterialIds();
        if (materialIds == null || materialIds.isBlank()) {
            return;
        }
        for (String id : materialIds.split(",")) {
            if (id == null || id.isBlank()) {
                continue;
            }
            MaterialEntity patch = new MaterialEntity();
            patch.setId(id);
            patch.setParseStatus(parseStatus);
            patch.setLatestParseJobId(latestParseJobId);
            patch.setUpdatedAt(timeProvider.now());
            materialRepository.update(patch);
        }
    }

    private String materialTitle(MaterialEntity material) {
        if (material == null) {
            return "未命名资料";
        }
        if (material.getTitle() != null && !material.getTitle().isBlank()) {
            return material.getTitle();
        }
        if (material.getOriginalFileName() != null && !material.getOriginalFileName().isBlank()) {
            return material.getOriginalFileName();
        }
        return "未命名资料";
    }

    private String normalizeSourceType(MaterialEntity material) {
        String raw = material == null ? null : material.getMaterialType();
        if (raw == null || raw.isBlank()) {
            raw = material == null ? null : material.getFileType();
        }
        if (raw == null || raw.isBlank()) {
            return "PDF";
        }
        return switch (raw.toUpperCase()) {
            case "PDF", "DOCX", "PPTX", "IMAGE", "AUDIO", "VIDEO" -> raw.toUpperCase();
            default -> "PDF";
        };
    }

    private String fragmentTypeFor(String sourceType) {
        return switch (sourceType) {
            case "DOCX" -> "HEADING";
            case "PPTX" -> "SLIDE_BLOCK";
            case "IMAGE" -> "OCR_BLOCK";
            case "AUDIO", "VIDEO" -> "TRANSCRIPT_SEGMENT";
            default -> "PARAGRAPH";
        };
    }

    private String anchorJsonFor(String sourceType, int index) {
        Map<String, Object> anchor = new LinkedHashMap<>();
        switch (sourceType) {
            case "DOCX" -> {
                anchor.put("headingLevel", 2);
                anchor.put("paragraph", index);
            }
            case "PPTX" -> {
                anchor.put("slide", 1);
                anchor.put("block", index);
            }
            case "IMAGE" -> anchor.put("block", index);
            case "AUDIO", "VIDEO" -> {
                anchor.put("startMs", (index - 1) * 3000);
                anchor.put("endMs", index * 3000);
            }
            default -> {
                anchor.put("page", 1);
                anchor.put("paragraph", index);
            }
        }
        return anchor.entrySet().stream()
                .map(entry -> "\"" + entry.getKey() + "\":" + serializeAnchorValue(entry.getValue()))
                .collect(Collectors.joining(",", "{", "}"));
    }

    private String serializeAnchorValue(Object value) {
        if (value instanceof Number || value instanceof Boolean) {
            return String.valueOf(value);
        }
        return "\"" + String.valueOf(value).replace("\"", "\\\"") + "\"";
    }
}
