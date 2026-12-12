package com.teachingagent.infra.adapter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.fragment.enums.FragmentSourceType;
import com.teachingagent.fragment.enums.FragmentType;
import com.teachingagent.material.entity.MaterialEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@ConditionalOnExpression(
        "'${app.providers.parse-engine:stub}' == 'ocr' " +
                "or '${app.providers.parse-engine:stub}' == 'router' " +
                "or '${app.providers.parse-engine:stub}' == 'hybrid'"
)
public class OcrParseEngineAdapter implements ParseEngineAdapter {

    private static final Logger log = LoggerFactory.getLogger(OcrParseEngineAdapter.class);
    private static final List<String> SUPPORTED_EXTENSIONS = List.of(".png", ".jpg", ".jpeg");
    private static final List<String> SUPPORTED_FILE_TYPES = List.of("PNG", "JPG", "JPEG");
    private static final List<String> SUPPORTED_MIME_TYPES = List.of("image/png", "image/jpg", "image/jpeg");

    private final ObjectStorageAdapter objectStorageAdapter;
    private final OcrAdapter ocrAdapter;
    private final ObjectMapper objectMapper;

    public OcrParseEngineAdapter(ObjectStorageAdapter objectStorageAdapter,
                                 OcrAdapter ocrAdapter,
                                 ObjectMapper objectMapper) {
        this.objectStorageAdapter = objectStorageAdapter;
        this.ocrAdapter = ocrAdapter;
        this.objectMapper = objectMapper;
    }

    @Override
    public ParseExecutionResult parse(ParseExecutionRequest request) {
        List<ParsedFragment> fragments = new ArrayList<>();
        int totalCharacters = 0;
        int succeededMaterials = 0;
        int failedMaterials = 0;
        int nextSequenceNo = 1;
        String firstErrorMessage = null;

        for (MaterialEntity material : request.materials()) {
            long startedAt = System.nanoTime();
            log.info("OCR parse started: parseJobId={}, materialId={}, provider={}",
                    request.parseJobId(), material == null ? "unknown" : material.getId(), provider());
            logRuntimeDetails(request, material);
            try {
                if (!supportsOcr(material)) {
                    throw new IllegalArgumentException("OCR only supports png/jpg/jpeg images");
                }
                byte[] content = objectStorageAdapter.readObject(material.getStoragePath());
                OcrAdapter.OcrResult ocrResult = ocrAdapter.recognize(content, preferredFileName(material));
                if (ocrResult.blocks() == null || ocrResult.blocks().isEmpty()) {
                    throw new IllegalStateException("PaddleOCR returned no text blocks");
                }

                int materialBlockCount = 0;
                for (OcrAdapter.OcrBlock block : ocrResult.blocks()) {
                    if (block == null || block.text() == null || block.text().isBlank()) {
                        continue;
                    }
                    int blockIndex = block.blockIndex() > 0 ? block.blockIndex() : materialBlockCount + 1;
                    String text = block.text().trim();
                    fragments.add(new ParsedFragment(
                            material.getId(),
                            FragmentSourceType.IMAGE.name(),
                            FragmentType.OCR_TEXT.name(),
                            nextSequenceNo++,
                            text,
                            summarize(text),
                            toAnchorJson(block, blockIndex),
                            tokenEstimate(text)
                    ));
                    materialBlockCount++;
                    totalCharacters += text.length();
                }

                if (materialBlockCount == 0) {
                    throw new IllegalStateException("PaddleOCR returned empty text blocks");
                }
                succeededMaterials++;
                long elapsedMs = elapsedMillis(startedAt);
                log.info("OCR parse succeeded: parseJobId={}, materialId={}, provider={}, elapsedMs={}, blocks={}, fragments={}",
                        request.parseJobId(), material.getId(), provider(), elapsedMs, materialBlockCount, materialBlockCount);
            } catch (Exception ex) {
                failedMaterials++;
                if (firstErrorMessage == null && ex.getMessage() != null && !ex.getMessage().isBlank()) {
                    firstErrorMessage = ex.getMessage();
                }
                long elapsedMs = elapsedMillis(startedAt);
                log.warn("OCR parse failed: parseJobId={}, materialId={}, provider={}, elapsedMs={}, reason={}",
                        request.parseJobId(),
                        material == null ? "unknown" : material.getId(),
                        provider(),
                        elapsedMs,
                        summarizeFailure(ex));
                log.debug("OCR parse failure detail: parseJobId={}, materialId={}",
                        request.parseJobId(), material == null ? "unknown" : material.getId(), ex);
            }
        }

        boolean success = failedMaterials == 0 || !fragments.isEmpty();
        return new ParseExecutionResult(
                success,
                success ? null : (firstErrorMessage == null ? "OCR parser failed for all materials" : firstErrorMessage),
                fragments.size(),
                totalCharacters,
                succeededMaterials,
                failedMaterials,
                fragments.isEmpty() ? "ocr-empty" : "ocr-succeeded:" + fragments.size(),
                fragments
        );
    }

    @Override
    public String provider() {
        return "ocr";
    }

    static boolean supportsOcr(MaterialEntity material) {
        return hasSupportedExtension(material)
                || matchesSupportedValue(material == null ? null : material.getFileType(), SUPPORTED_FILE_TYPES)
                || matchesSupportedValue(material == null ? null : material.getMimeType(), SUPPORTED_MIME_TYPES);
    }

    private static boolean hasSupportedExtension(MaterialEntity material) {
        return hasSupportedExtension(material == null ? null : material.getOriginalFileName())
                || hasSupportedExtension(material == null ? null : material.getFileName());
    }

    private static boolean hasSupportedExtension(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return false;
        }
        String lowerCase = fileName.toLowerCase();
        return SUPPORTED_EXTENSIONS.stream().anyMatch(lowerCase::endsWith);
    }

    private static boolean matchesSupportedValue(String value, List<String> supportedValues) {
        if (value == null || value.isBlank()) {
            return false;
        }
        return supportedValues.stream().anyMatch(candidate -> candidate.equalsIgnoreCase(value));
    }

    private String preferredFileName(MaterialEntity material) {
        if (material == null) {
            return "ocr-image.png";
        }
        if (material.getOriginalFileName() != null && !material.getOriginalFileName().isBlank()) {
            return material.getOriginalFileName();
        }
        if (material.getFileName() != null && !material.getFileName().isBlank()) {
            return material.getFileName();
        }
        return "ocr-image.png";
    }

    private String summarize(String text) {
        return text.length() <= 80 ? text : text.substring(0, 80);
    }

    private int tokenEstimate(String text) {
        return Math.max(1, text.length() / 2);
    }

    private void logRuntimeDetails(ParseExecutionRequest request, MaterialEntity material) {
        if (!(ocrAdapter instanceof PaddleOcrAdapter paddleOcrAdapter)) {
            return;
        }
        log.debug("OCR runtime details: parseJobId={}, materialId={}, provider={}, pythonCommand={}, scriptPath={}",
                request.parseJobId(),
                material == null ? "unknown" : material.getId(),
                provider(),
                paddleOcrAdapter.configuredPythonCommand(),
                paddleOcrAdapter.configuredScriptReference());
    }

    private long elapsedMillis(long startedAt) {
        return java.time.Duration.ofNanos(System.nanoTime() - startedAt).toMillis();
    }

    private String summarizeFailure(Exception ex) {
        if (ex == null || ex.getMessage() == null || ex.getMessage().isBlank()) {
            return "unknown OCR failure";
        }
        return ex.getMessage().length() <= 240 ? ex.getMessage() : ex.getMessage().substring(0, 240);
    }

    private String toAnchorJson(OcrAdapter.OcrBlock block, int blockIndex) {
        Map<String, Object> anchor = new LinkedHashMap<>();
        anchor.put("elementType", "ocr_block");
        anchor.put("block", blockIndex);
        anchor.put("blockIndex", blockIndex);
        anchor.put("imageIndex", 1);
        anchor.put("orderIndex", blockIndex);
        if (block.confidence() != null) {
            anchor.put("confidence", block.confidence());
        }
        if (block.bbox() != null) {
            Map<String, Object> bbox = new LinkedHashMap<>();
            bbox.put("x", block.bbox().x());
            bbox.put("y", block.bbox().y());
            bbox.put("width", block.bbox().width());
            bbox.put("height", block.bbox().height());
            anchor.put("bbox", bbox);
        }
        if (block.coordinates() != null && !block.coordinates().isEmpty()) {
            List<Map<String, Object>> coordinates = new ArrayList<>();
            for (OcrAdapter.Point point : block.coordinates()) {
                if (point == null) {
                    continue;
                }
                Map<String, Object> coordinate = new LinkedHashMap<>();
                coordinate.put("x", point.x());
                coordinate.put("y", point.y());
                coordinates.add(coordinate);
            }
            if (!coordinates.isEmpty()) {
                anchor.put("coordinates", coordinates);
            }
        }
        try {
            return objectMapper.writeValueAsString(anchor);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize OCR anchor", ex);
        }
    }
}
