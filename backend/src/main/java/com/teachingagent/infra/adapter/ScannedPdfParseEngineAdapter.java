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
        "'${app.providers.parse-engine:stub}' == 'router' " +
                "or '${app.providers.parse-engine:stub}' == 'hybrid'"
)
public class ScannedPdfParseEngineAdapter implements ParseEngineAdapter {

    private static final Logger log = LoggerFactory.getLogger(ScannedPdfParseEngineAdapter.class);

    private final ObjectStorageAdapter objectStorageAdapter;
    private final PdfPageExtractorAdapter pdfPageExtractorAdapter;
    private final OcrAdapter ocrAdapter;
    private final ObjectMapper objectMapper;

    public ScannedPdfParseEngineAdapter(ObjectStorageAdapter objectStorageAdapter,
                                        PdfPageExtractorAdapter pdfPageExtractorAdapter,
                                        OcrAdapter ocrAdapter,
                                        ObjectMapper objectMapper) {
        this.objectStorageAdapter = objectStorageAdapter;
        this.pdfPageExtractorAdapter = pdfPageExtractorAdapter;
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
            String materialId = material == null ? "unknown" : material.getId();
            log.info("Scanned PDF parse started: parseJobId={}, materialId={}, provider={}",
                    request.parseJobId(), materialId, provider());
            try {
                if (!supportsPdf(material)) {
                    throw new IllegalArgumentException("Scanned PDF parser only supports pdf materials");
                }

                byte[] pdfBytes = objectStorageAdapter.readObject(material.getStoragePath());
                int pageCount = pdfPageExtractorAdapter.getPageCount(pdfBytes);
                if (pageCount < 1) {
                    throw new IllegalStateException("PDF has no pages to OCR");
                }

                List<ParsedFragment> materialFragments = new ArrayList<>();
                int materialCharacters = 0;
                int materialSequenceNo = nextSequenceNo;

                for (int pageIndex = 1; pageIndex <= pageCount; pageIndex++) {
                    byte[] pageImage = pdfPageExtractorAdapter.renderPageToImage(pdfBytes, pageIndex);
                    OcrAdapter.OcrResult ocrResult = ocrAdapter.recognize(pageImage, pageImageName(material, pageIndex));
                    if (ocrResult.blocks() == null || ocrResult.blocks().isEmpty()) {
                        throw new IllegalStateException("PaddleOCR returned no text blocks for PDF page " + pageIndex);
                    }

                    int pageBlockCount = 0;
                    for (OcrAdapter.OcrBlock block : ocrResult.blocks()) {
                        if (block == null || block.text() == null || block.text().isBlank()) {
                            continue;
                        }
                        int blockIndex = block.blockIndex() > 0 ? block.blockIndex() : pageBlockCount + 1;
                        String text = block.text().trim();
                        int sequenceNo = materialSequenceNo++;
                        materialFragments.add(new ParsedFragment(
                                material.getId(),
                                FragmentSourceType.PDF.name(),
                                FragmentType.OCR_TEXT.name(),
                                sequenceNo,
                                text,
                                summarize(text),
                                toAnchorJson(block, pageIndex, blockIndex, sequenceNo),
                                tokenEstimate(text)
                        ));
                        materialCharacters += text.length();
                        pageBlockCount++;
                    }

                    if (pageBlockCount == 0) {
                        throw new IllegalStateException("PaddleOCR returned empty text blocks for PDF page " + pageIndex);
                    }
                }

                fragments.addAll(materialFragments);
                totalCharacters += materialCharacters;
                nextSequenceNo = materialSequenceNo;
                succeededMaterials++;
                long elapsedMs = elapsedMillis(startedAt);
                log.info("Scanned PDF parse succeeded: parseJobId={}, materialId={}, provider={}, elapsedMs={}, pages={}, fragments={}",
                        request.parseJobId(), material.getId(), provider(), elapsedMs, pageCount, materialFragments.size());
            } catch (Exception ex) {
                failedMaterials++;
                if (firstErrorMessage == null && ex.getMessage() != null && !ex.getMessage().isBlank()) {
                    firstErrorMessage = ex.getMessage();
                }
                long elapsedMs = elapsedMillis(startedAt);
                log.warn("Scanned PDF parse failed: parseJobId={}, materialId={}, provider={}, elapsedMs={}, reason={}",
                        request.parseJobId(), materialId, provider(), elapsedMs, summarizeFailure(ex));
                log.debug("Scanned PDF parse failure detail: parseJobId={}, materialId={}", request.parseJobId(), materialId, ex);
            }
        }

        boolean success = failedMaterials == 0 || !fragments.isEmpty();
        return new ParseExecutionResult(
                success,
                success ? null : (firstErrorMessage == null ? "Scanned PDF parser failed for all materials" : firstErrorMessage),
                fragments.size(),
                totalCharacters,
                succeededMaterials,
                failedMaterials,
                fragments.isEmpty() ? "scanned-pdf-empty" : "scanned-pdf-succeeded:" + fragments.size(),
                fragments
        );
    }

    @Override
    public String provider() {
        return "scanned-pdf";
    }

    static boolean supportsPdf(MaterialEntity material) {
        return hasPdfExtension(material)
                || matchesPdfValue(material == null ? null : material.getMaterialType())
                || matchesPdfValue(material == null ? null : material.getFileType())
                || matchesPdfMimeType(material);
    }

    private static boolean hasPdfExtension(MaterialEntity material) {
        return hasPdfExtension(material == null ? null : material.getOriginalFileName())
                || hasPdfExtension(material == null ? null : material.getFileName());
    }

    private static boolean hasPdfExtension(String fileName) {
        return fileName != null && fileName.toLowerCase().endsWith(".pdf");
    }

    private static boolean matchesPdfValue(String value) {
        return value != null && "PDF".equalsIgnoreCase(value);
    }

    private static boolean matchesPdfMimeType(MaterialEntity material) {
        return material != null
                && material.getMimeType() != null
                && "application/pdf".equalsIgnoreCase(material.getMimeType());
    }

    private String pageImageName(MaterialEntity material, int pageIndex) {
        String fileName = material == null ? null : material.getOriginalFileName();
        if (fileName == null || fileName.isBlank()) {
            fileName = material == null ? null : material.getFileName();
        }
        if (fileName == null || fileName.isBlank()) {
            fileName = "scanned-pdf.pdf";
        }
        int extensionIndex = fileName.toLowerCase().lastIndexOf(".pdf");
        String baseName = extensionIndex > 0 ? fileName.substring(0, extensionIndex) : fileName;
        return baseName + "-page-" + pageIndex + ".png";
    }

    private String summarize(String text) {
        return text.length() <= 80 ? text : text.substring(0, 80);
    }

    private int tokenEstimate(String text) {
        return Math.max(1, text.length() / 2);
    }

    private long elapsedMillis(long startedAt) {
        return java.time.Duration.ofNanos(System.nanoTime() - startedAt).toMillis();
    }

    private String summarizeFailure(Exception ex) {
        if (ex == null || ex.getMessage() == null || ex.getMessage().isBlank()) {
            return "unknown scanned PDF failure";
        }
        return ex.getMessage().length() <= 240 ? ex.getMessage() : ex.getMessage().substring(0, 240);
    }

    private String toAnchorJson(OcrAdapter.OcrBlock block, int pageIndex, int blockIndex, int orderIndex) {
        Map<String, Object> anchor = new LinkedHashMap<>();
        anchor.put("elementType", "ocr_block");
        anchor.put("page", pageIndex);
        anchor.put("pageIndex", pageIndex);
        anchor.put("block", blockIndex);
        anchor.put("blockIndex", blockIndex);
        anchor.put("orderIndex", orderIndex);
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
            throw new IllegalStateException("Failed to serialize scanned PDF OCR anchor", ex);
        }
    }
}
