package com.teachingagent.infra.adapter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.material.entity.MaterialEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
@ConditionalOnExpression(
        "'${app.providers.parse-engine:stub}' == 'router' " +
                "or '${app.providers.parse-engine:stub}' == 'hybrid'"
)
public class VideoPreprocessParseEngineAdapter implements ParseEngineAdapter {

    private static final Logger log = LoggerFactory.getLogger(VideoPreprocessParseEngineAdapter.class);
    private static final List<String> SUPPORTED_EXTENSIONS = List.of(".mp4", ".mov");
    private static final List<String> SUPPORTED_MIME_TYPES = List.of("video/mp4", "video/quicktime");
    private static final int SUMMARY_MAX_LENGTH = 900;

    private final ObjectStorageAdapter objectStorageAdapter;
    private final FfmpegAdapter ffmpegAdapter;
    private final ObjectMapper objectMapper;

    public VideoPreprocessParseEngineAdapter(ObjectStorageAdapter objectStorageAdapter,
                                             FfmpegAdapter ffmpegAdapter,
                                             ObjectMapper objectMapper) {
        this.objectStorageAdapter = objectStorageAdapter;
        this.ffmpegAdapter = ffmpegAdapter;
        this.objectMapper = objectMapper;
    }

    @Override
    public ParseExecutionResult parse(ParseExecutionRequest request) {
        List<ParseOutput> outputs = new ArrayList<>();
        List<Map<String, Object>> materialSummaries = new ArrayList<>();
        int succeededMaterials = 0;
        int failedMaterials = 0;
        String firstErrorMessage = null;

        for (MaterialEntity material : request.materials()) {
            long startedAt = System.nanoTime();
            String materialId = material == null ? "unknown" : material.getId();
            log.info("Video preprocess started: parseJobId={}, materialId={}, provider={}",
                    request.parseJobId(), materialId, provider());
            try {
                if (!supportsVideo(material)) {
                    throw new IllegalArgumentException("Video preprocess only supports mp4/mov materials");
                }
                byte[] videoBytes = objectStorageAdapter.readObject(material.getStoragePath());
                FfmpegAdapter.VideoPreprocessResult preprocessResult = ffmpegAdapter.preprocess(new FfmpegAdapter.VideoSource(
                        videoBytes,
                        preferredFileName(material),
                        material == null ? null : material.getMimeType()
                ));
                if (preprocessResult.audio() == null || preprocessResult.audio().bytes() == null || preprocessResult.audio().bytes().length == 0) {
                    throw new IllegalStateException("FFmpeg audio extraction completed but audio bytes are empty");
                }
                if (preprocessResult.keyFrames() == null || preprocessResult.keyFrames().isEmpty()) {
                    throw new IllegalStateException("FFmpeg key frame extraction completed but frame bytes are empty");
                }

                String storageBase = storageBase(request.projectId(), request.parseJobId(), materialId);
                ObjectStorageAdapter.StoredObject audioStored = objectStorageAdapter.upload(
                        storageBase + "/audio/" + safeFileName(preprocessResult.audio().fileName(), "audio.wav"),
                        preprocessResult.audio().bytes(),
                        normalizeMimeType(preprocessResult.audio().mimeType(), "audio/wav")
                );
                outputs.add(new ParseOutput(
                        materialId,
                        "AUDIO",
                        audioStored.storagePath(),
                        normalizeMimeType(preprocessResult.audio().mimeType(), "audio/wav"),
                        1,
                        preprocessResult.durationSeconds()
                ));

                String framePrefixStoragePath = null;
                int keyFrameCount = 0;
                for (FfmpegAdapter.ExtractedFrame frame : preprocessResult.keyFrames()) {
                    String frameFileName = safeFileName(frame.fileName(), String.format(Locale.ROOT, "frame-%03d.png", frame.frameIndex()));
                    ObjectStorageAdapter.StoredObject frameStored = objectStorageAdapter.upload(
                            storageBase + "/frames/" + frameFileName,
                            frame.bytes(),
                            normalizeMimeType(frame.mimeType(), "image/png")
                    );
                    if (framePrefixStoragePath == null) {
                        framePrefixStoragePath = parentPrefix(frameStored.storagePath());
                    }
                    outputs.add(new ParseOutput(
                            materialId,
                            "KEY_FRAME",
                            frameStored.storagePath(),
                            normalizeMimeType(frame.mimeType(), "image/png"),
                            frame.frameIndex(),
                            null
                    ));
                    keyFrameCount++;
                }

                materialSummaries.add(materialSummary(
                        materialId,
                        preprocessResult.durationSeconds(),
                        audioStored.storagePath(),
                        normalizeMimeType(preprocessResult.audio().mimeType(), "audio/wav"),
                        keyFrameCount,
                        framePrefixStoragePath
                ));
                succeededMaterials++;
                long elapsedMs = elapsedMillis(startedAt);
                log.info("Video preprocess succeeded: parseJobId={}, materialId={}, provider={}, elapsedMs={}, durationSeconds={}, audioPath={}, keyFrameCount={}",
                        request.parseJobId(),
                        materialId,
                        provider(),
                        elapsedMs,
                        preprocessResult.durationSeconds(),
                        audioStored.storagePath(),
                        keyFrameCount);
            } catch (Exception ex) {
                failedMaterials++;
                if (firstErrorMessage == null && ex.getMessage() != null && !ex.getMessage().isBlank()) {
                    firstErrorMessage = ex.getMessage();
                }
                long elapsedMs = elapsedMillis(startedAt);
                log.warn("Video preprocess failed: parseJobId={}, materialId={}, provider={}, elapsedMs={}, reason={}",
                        request.parseJobId(), materialId, provider(), elapsedMs, summarizeFailure(ex));
                log.debug("Video preprocess failure detail: parseJobId={}, materialId={}", request.parseJobId(), materialId, ex);
            }
        }

        boolean success = failedMaterials == 0 || !outputs.isEmpty();
        return new ParseExecutionResult(
                success,
                success ? null : (firstErrorMessage == null ? "Video preprocess failed for all materials" : firstErrorMessage),
                0,
                0,
                succeededMaterials,
                failedMaterials,
                buildSummary(materialSummaries),
                outputs,
                List.of()
        );
    }

    @Override
    public String provider() {
        return "video-preprocess";
    }

    static boolean supportsVideo(MaterialEntity material) {
        if (material == null) {
            return false;
        }
        if (hasSupportedExtension(material.getOriginalFileName()) || hasSupportedExtension(material.getFileName())) {
            return true;
        }
        String mimeType = material.getMimeType();
        if (mimeType != null && SUPPORTED_MIME_TYPES.stream().anyMatch(candidate -> candidate.equalsIgnoreCase(mimeType))) {
            return true;
        }
        return false;
    }

    private static boolean hasSupportedExtension(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return false;
        }
        String lowerCase = fileName.toLowerCase(Locale.ROOT);
        return SUPPORTED_EXTENSIONS.stream().anyMatch(lowerCase::endsWith);
    }

    private String preferredFileName(MaterialEntity material) {
        if (material != null && material.getOriginalFileName() != null && !material.getOriginalFileName().isBlank()) {
            return material.getOriginalFileName();
        }
        if (material != null && material.getFileName() != null && !material.getFileName().isBlank()) {
            return material.getFileName();
        }
        return "video.mp4";
    }

    private String storageBase(String projectId, String parseJobId, String materialId) {
        String safeProjectId = (projectId == null || projectId.isBlank()) ? "unknown-project" : projectId;
        String safeParseJobId = (parseJobId == null || parseJobId.isBlank()) ? "unknown-parse-job" : parseJobId;
        String safeMaterialId = (materialId == null || materialId.isBlank()) ? "unknown-material" : materialId;
        return safeProjectId + "/parse-jobs/" + safeParseJobId + "/materials/" + safeMaterialId + "/video-preprocess";
    }

    private String safeFileName(String fileName, String fallback) {
        String candidate = (fileName == null || fileName.isBlank()) ? fallback : fileName;
        return candidate.replaceAll("[^A-Za-z0-9._-]", "-");
    }

    private String normalizeMimeType(String mimeType, String fallback) {
        return (mimeType == null || mimeType.isBlank()) ? fallback : mimeType;
    }

    private String parentPrefix(String storagePath) {
        if (storagePath == null || storagePath.isBlank()) {
            return "";
        }
        int slashIndex = storagePath.lastIndexOf('/');
        return slashIndex < 0 ? storagePath : storagePath.substring(0, slashIndex + 1);
    }

    private long elapsedMillis(long startedAt) {
        return java.time.Duration.ofNanos(System.nanoTime() - startedAt).toMillis();
    }

    private String summarizeFailure(Exception ex) {
        if (ex == null || ex.getMessage() == null || ex.getMessage().isBlank()) {
            return "unknown video preprocess failure";
        }
        return ex.getMessage().length() <= 240 ? ex.getMessage() : ex.getMessage().substring(0, 240);
    }

    private Map<String, Object> materialSummary(String materialId,
                                                Integer durationSeconds,
                                                String audioPath,
                                                String audioMimeType,
                                                int keyFrameCount,
                                                String keyFramePathPrefix) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("materialId", materialId);
        summary.put("durationSeconds", durationSeconds);
        summary.put("audioPath", audioPath);
        summary.put("audioMimeType", audioMimeType);
        summary.put("keyFrameCount", keyFrameCount);
        summary.put("keyFramePathPrefix", keyFramePathPrefix);
        return summary;
    }

    private String buildSummary(List<Map<String, Object>> materialSummaries) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("type", "video-preprocess");
        summary.put("materials", materialSummaries);
        try {
            String json = objectMapper.writeValueAsString(summary);
            return json.length() <= SUMMARY_MAX_LENGTH ? json : json.substring(0, SUMMARY_MAX_LENGTH);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize video preprocess summary", ex);
        }
    }
}
