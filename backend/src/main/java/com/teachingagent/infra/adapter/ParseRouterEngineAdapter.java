package com.teachingagent.infra.adapter;

import com.teachingagent.material.entity.MaterialEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
@Primary
@ConditionalOnExpression(
        "'${app.providers.parse-engine:stub}' == 'router' " +
                "or '${app.providers.parse-engine:stub}' == 'hybrid'"
)
public class ParseRouterEngineAdapter implements ParseEngineAdapter {

    private static final Logger log = LoggerFactory.getLogger(ParseRouterEngineAdapter.class);
    private static final String DOCX_MIME = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private static final String PPTX_MIME = "application/vnd.openxmlformats-officedocument.presentationml.presentation";

    private final ObjectStorageAdapter objectStorageAdapter;
    private final TikaParseEngineAdapter tikaParseEngineAdapter;
    private final PoiParseEngineAdapter poiParseEngineAdapter;
    private final OcrParseEngineAdapter ocrParseEngineAdapter;
    private final PdfPageExtractorAdapter pdfPageExtractorAdapter;
    private final ScannedPdfParseEngineAdapter scannedPdfParseEngineAdapter;
    private final VideoPreprocessParseEngineAdapter videoPreprocessParseEngineAdapter;

    public ParseRouterEngineAdapter(ObjectStorageAdapter objectStorageAdapter,
                                    TikaParseEngineAdapter tikaParseEngineAdapter,
                                    PoiParseEngineAdapter poiParseEngineAdapter,
                                    OcrParseEngineAdapter ocrParseEngineAdapter,
                                    PdfPageExtractorAdapter pdfPageExtractorAdapter,
                                    ScannedPdfParseEngineAdapter scannedPdfParseEngineAdapter,
                                    VideoPreprocessParseEngineAdapter videoPreprocessParseEngineAdapter) {
        this.objectStorageAdapter = objectStorageAdapter;
        this.tikaParseEngineAdapter = tikaParseEngineAdapter;
        this.poiParseEngineAdapter = poiParseEngineAdapter;
        this.ocrParseEngineAdapter = ocrParseEngineAdapter;
        this.pdfPageExtractorAdapter = pdfPageExtractorAdapter;
        this.scannedPdfParseEngineAdapter = scannedPdfParseEngineAdapter;
        this.videoPreprocessParseEngineAdapter = videoPreprocessParseEngineAdapter;
    }

    @Override
    public ParseExecutionResult parse(ParseExecutionRequest request) {
        List<ParsedFragment> fragments = new ArrayList<>();
        List<ParseOutput> outputs = new ArrayList<>();
        int totalCharacters = 0;
        int succeededMaterials = 0;
        int failedMaterials = 0;
        int nextSequenceNo = 1;
        int poiRouted = 0;
        int ocrRouted = 0;
        int scannedPdfRouted = 0;
        int tikaRouted = 0;
        int videoRouted = 0;
        String firstErrorMessage = null;
        List<String> videoSummaries = new ArrayList<>();

        for (MaterialEntity material : request.materials()) {
            ParseEngineAdapter delegate = selectDelegate(request, material);
            if (delegate == poiParseEngineAdapter) {
                poiRouted++;
            } else if (delegate == ocrParseEngineAdapter) {
                ocrRouted++;
            } else if (delegate == scannedPdfParseEngineAdapter) {
                scannedPdfRouted++;
            } else if (delegate == videoPreprocessParseEngineAdapter) {
                videoRouted++;
            } else {
                tikaRouted++;
            }
            try {
                ParseExecutionResult materialResult = delegate.parse(new ParseExecutionRequest(
                        request.parseJobId(),
                        request.projectId(),
                        request.parseMode(),
                        List.of(material),
                        request.mockFail()
                ));
                succeededMaterials += materialResult.succeededMaterials();
                failedMaterials += materialResult.failedMaterials();
                totalCharacters += materialResult.totalCharacters();
                if (firstErrorMessage == null && materialResult.errorMessage() != null && !materialResult.errorMessage().isBlank()) {
                    firstErrorMessage = materialResult.errorMessage();
                }
                outputs.addAll(materialResult.outputs());
                if (delegate == videoPreprocessParseEngineAdapter
                        && materialResult.summaryText() != null
                        && !materialResult.summaryText().isBlank()) {
                    videoSummaries.add(materialResult.summaryText());
                }
                for (ParsedFragment fragment : materialResult.fragments()) {
                    fragments.add(new ParsedFragment(
                            fragment.materialId(),
                            fragment.sourceType(),
                            fragment.fragmentType(),
                            nextSequenceNo++,
                            fragment.contentText(),
                            fragment.contentSummary(),
                            fragment.anchorJson(),
                            fragment.tokenCount()
                    ));
                }
            } catch (Exception ex) {
                failedMaterials++;
                if (firstErrorMessage == null) {
                    firstErrorMessage = ex.getMessage();
                }
                log.warn("Routed parse failed for material {}", material == null ? "unknown" : material.getId(), ex);
            }
        }

        boolean success = failedMaterials == 0 || !fragments.isEmpty() || !outputs.isEmpty();
        return new ParseExecutionResult(
                success,
                success ? null : (firstErrorMessage == null || firstErrorMessage.isBlank()
                        ? "Router parser failed for all materials"
                        : firstErrorMessage),
                fragments.size(),
                totalCharacters,
                succeededMaterials,
                failedMaterials,
                buildSummary(fragments, outputs, poiRouted, ocrRouted, scannedPdfRouted, tikaRouted, videoRouted, videoSummaries),
                outputs,
                fragments
        );
    }

    @Override
    public String provider() {
        return "router";
    }

    private boolean shouldUsePoi(MaterialEntity material) {
        return isDocx(material) || isPptx(material);
    }

    private ParseEngineAdapter selectDelegate(ParseExecutionRequest request, MaterialEntity material) {
        if (shouldUsePoi(material)) {
            return poiParseEngineAdapter;
        }
        if (VideoPreprocessParseEngineAdapter.supportsVideo(material)) {
            return videoPreprocessParseEngineAdapter;
        }
        if (ScannedPdfParseEngineAdapter.supportsPdf(material)) {
            return selectPdfDelegate(request, material);
        }
        if (OcrParseEngineAdapter.supportsOcr(material)) {
            return ocrParseEngineAdapter;
        }
        return tikaParseEngineAdapter;
    }

    private ParseEngineAdapter selectPdfDelegate(ParseExecutionRequest request, MaterialEntity material) {
        try {
            byte[] pdfBytes = objectStorageAdapter.readObject(material.getStoragePath());
            boolean scannedPdf = pdfPageExtractorAdapter.isScannedPdf(pdfBytes);
            if (scannedPdf) {
                log.info("Router selected scanned PDF parser: parseJobId={}, materialId={}, provider={}",
                        request.parseJobId(), material == null ? "unknown" : material.getId(), scannedPdfParseEngineAdapter.provider());
                return scannedPdfParseEngineAdapter;
            }
            log.debug("Router selected Tika for text PDF: parseJobId={}, materialId={}",
                    request.parseJobId(), material == null ? "unknown" : material.getId());
            return tikaParseEngineAdapter;
        } catch (Exception ex) {
            log.warn("PDF route inspection failed, falling back to Tika: parseJobId={}, materialId={}",
                    request.parseJobId(), material == null ? "unknown" : material.getId(), ex);
            return tikaParseEngineAdapter;
        }
    }

    private boolean isDocx(MaterialEntity material) {
        return hasExtension(material, ".docx")
                || matchesAnyIgnoreCase(material == null ? null : material.getMaterialType(), "DOCX")
                || matchesAnyIgnoreCase(material == null ? null : material.getFileType(), "DOCX")
                || matchesMimeType(material, DOCX_MIME);
    }

    private boolean isPptx(MaterialEntity material) {
        return hasExtension(material, ".pptx")
                || matchesAnyIgnoreCase(material == null ? null : material.getMaterialType(), "PPTX")
                || matchesAnyIgnoreCase(material == null ? null : material.getFileType(), "PPTX")
                || matchesMimeType(material, PPTX_MIME);
    }

    private boolean hasExtension(MaterialEntity material, String extension) {
        return hasExtension(material == null ? null : material.getOriginalFileName(), extension)
                || hasExtension(material == null ? null : material.getFileName(), extension);
    }

    private boolean hasExtension(String fileName, String extension) {
        return fileName != null && fileName.toLowerCase().endsWith(extension);
    }

    private boolean matchesAnyIgnoreCase(String value, String... candidates) {
        if (value == null || value.isBlank()) {
            return false;
        }
        for (String candidate : candidates) {
            if (candidate.equalsIgnoreCase(value)) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesMimeType(MaterialEntity material, String mimeType) {
        return material != null
                && material.getMimeType() != null
                && mimeType.equalsIgnoreCase(material.getMimeType());
    }

    private String buildSummary(List<ParsedFragment> fragments,
                                List<ParseOutput> outputs,
                                int poiRouted,
                                int ocrRouted,
                                int scannedPdfRouted,
                                int tikaRouted,
                                int videoRouted,
                                List<String> videoSummaries) {
        boolean hasConsumableOutputs = (outputs != null && !outputs.isEmpty()) || (fragments != null && !fragments.isEmpty());
        String base = hasConsumableOutputs
                ? "router-succeeded:" + fragments.size() + ":poi=" + poiRouted + ",ocr=" + ocrRouted + ",scannedPdf=" + scannedPdfRouted + ",tika=" + tikaRouted + ",video=" + videoRouted
                : "router-empty:poi=" + poiRouted + ",ocr=" + ocrRouted + ",scannedPdf=" + scannedPdfRouted + ",tika=" + tikaRouted + ",video=" + videoRouted;
        if (videoSummaries == null || videoSummaries.isEmpty()) {
            return base;
        }
        String detail = String.join("|", videoSummaries);
        String combined = base + ";videoDetails=" + detail;
        return combined.length() <= 1000 ? combined : combined.substring(0, 1000);
    }
}
