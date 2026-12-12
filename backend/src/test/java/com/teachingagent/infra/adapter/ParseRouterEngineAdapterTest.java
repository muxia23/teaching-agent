package com.teachingagent.infra.adapter;

import com.teachingagent.material.entity.MaterialEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ParseRouterEngineAdapterTest {

    private static final String PPTX_MIME = "application/vnd.openxmlformats-officedocument.presentationml.presentation";

    @Mock
    private ObjectStorageAdapter objectStorageAdapter;
    @Mock
    private TikaParseEngineAdapter tikaParseEngineAdapter;
    @Mock
    private PoiParseEngineAdapter poiParseEngineAdapter;
    @Mock
    private OcrParseEngineAdapter ocrParseEngineAdapter;
    @Mock
    private PdfPageExtractorAdapter pdfPageExtractorAdapter;
    @Mock
    private ScannedPdfParseEngineAdapter scannedPdfParseEngineAdapter;
    @Mock
    private VideoPreprocessParseEngineAdapter videoPreprocessParseEngineAdapter;

    private ParseRouterEngineAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new ParseRouterEngineAdapter(
                objectStorageAdapter,
                tikaParseEngineAdapter,
                poiParseEngineAdapter,
                ocrParseEngineAdapter,
                pdfPageExtractorAdapter,
                scannedPdfParseEngineAdapter,
                videoPreprocessParseEngineAdapter
        );
    }

    @Test
    void shouldRouteDocxToPoiByFileExtension() {
        MaterialEntity material = material("mat_docx", "lesson-plan.docx", null, null, null);
        when(poiParseEngineAdapter.parse(any())).thenReturn(successfulResult("mat_docx", "DOCX", "HEADING", "poi-succeeded:1"));

        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(
                new ParseEngineAdapter.ParseExecutionRequest("parse_docx", "proj_1", "AUTO", List.of(material), false)
        );

        assertThat(adapter.provider()).isEqualTo("router");
        assertThat(result.success()).isTrue();
        assertThat(result.totalFragments()).isEqualTo(1);
        assertThat(result.summaryText()).contains("poi=1").contains("ocr=0").contains("tika=0");
        assertThat(result.fragments()).extracting(ParseEngineAdapter.ParsedFragment::sequenceNo).containsExactly(1);

        verify(poiParseEngineAdapter).parse(argThat(request ->
                "parse_docx".equals(request.parseJobId())
                        && request.materials().size() == 1
                        && "mat_docx".equals(request.materials().get(0).getId())
        ));
        verify(tikaParseEngineAdapter, never()).parse(any());
        verify(ocrParseEngineAdapter, never()).parse(any());
    }

    @Test
    void shouldRoutePptxToPoiByMimeType() {
        MaterialEntity material = material("mat_pptx", "slides.bin", PPTX_MIME, "bin", null);
        when(poiParseEngineAdapter.parse(any())).thenReturn(successfulResult("mat_pptx", "PPTX", "SLIDE_BLOCK", "poi-succeeded:1"));

        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(
                new ParseEngineAdapter.ParseExecutionRequest("parse_pptx", "proj_1", "AUTO", List.of(material), false)
        );

        assertThat(result.success()).isTrue();
        assertThat(result.succeededMaterials()).isEqualTo(1);
        assertThat(result.failedMaterials()).isEqualTo(0);
        assertThat(result.summaryText()).contains("poi=1").contains("ocr=0").contains("tika=0");

        verify(poiParseEngineAdapter).parse(argThat(request ->
                request.materials().size() == 1
                        && "mat_pptx".equals(request.materials().get(0).getId())
        ));
        verify(tikaParseEngineAdapter, never()).parse(any());
        verify(ocrParseEngineAdapter, never()).parse(any());
    }

    @Test
    void shouldRouteTxtAndPdfToTikaAndReindexFragments() {
        MaterialEntity txt = material("mat_txt", "lesson.txt", "text/plain", "TXT", null);
        MaterialEntity pdf = material("mat_pdf", "lesson.pdf", "application/pdf", "PDF", null);
        when(objectStorageAdapter.readObject(pdf.getStoragePath())).thenReturn(new byte[] {1, 2, 3});
        when(pdfPageExtractorAdapter.isScannedPdf(any(byte[].class))).thenReturn(false);
        when(tikaParseEngineAdapter.parse(any()))
                .thenReturn(successfulResult("mat_txt", "PDF", "PARAGRAPH", "tika-succeeded:1"))
                .thenReturn(successfulResult("mat_pdf", "PDF", "PARAGRAPH", "tika-succeeded:1"));

        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(
                new ParseEngineAdapter.ParseExecutionRequest("parse_tika", "proj_1", "AUTO", List.of(txt, pdf), false)
        );

        assertThat(result.success()).isTrue();
        assertThat(result.succeededMaterials()).isEqualTo(2);
        assertThat(result.failedMaterials()).isEqualTo(0);
        assertThat(result.totalFragments()).isEqualTo(2);
        assertThat(result.summaryText()).contains("poi=0").contains("ocr=0").contains("tika=2");
        assertThat(result.fragments()).extracting(ParseEngineAdapter.ParsedFragment::sequenceNo).containsExactly(1, 2);
        assertThat(result.fragments()).extracting(ParseEngineAdapter.ParsedFragment::materialId).containsExactly("mat_txt", "mat_pdf");

        verify(tikaParseEngineAdapter, times(2)).parse(any());
        verify(poiParseEngineAdapter, never()).parse(any());
        verify(ocrParseEngineAdapter, never()).parse(any());
        verify(scannedPdfParseEngineAdapter, never()).parse(any());
    }

    @Test
    void shouldRouteScannedPdfToScannedPdfAdapter() {
        MaterialEntity pdf = material("mat_scan_pdf", "scan.pdf", "application/pdf", "PDF", "PDF");
        when(objectStorageAdapter.readObject(pdf.getStoragePath())).thenReturn(new byte[] {9, 8, 7});
        when(pdfPageExtractorAdapter.isScannedPdf(any(byte[].class))).thenReturn(true);
        when(scannedPdfParseEngineAdapter.parse(any()))
                .thenReturn(successfulResult("mat_scan_pdf", "PDF", "OCR_TEXT", "scanned-pdf-succeeded:1"));

        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(
                new ParseEngineAdapter.ParseExecutionRequest("parse_scan_pdf", "proj_1", "AUTO", List.of(pdf), false)
        );

        assertThat(result.success()).isTrue();
        assertThat(result.totalFragments()).isEqualTo(1);
        assertThat(result.summaryText()).contains("poi=0").contains("ocr=0").contains("scannedPdf=1").contains("tika=0");

        verify(scannedPdfParseEngineAdapter).parse(argThat(request ->
                request.materials().size() == 1
                        && "mat_scan_pdf".equals(request.materials().get(0).getId())
        ));
        verify(tikaParseEngineAdapter, never()).parse(any());
        verify(poiParseEngineAdapter, never()).parse(any());
        verify(ocrParseEngineAdapter, never()).parse(any());
    }

    @Test
    void shouldRouteSupportedImagesToOcr() {
        MaterialEntity material = material("mat_img", "scan.png", "image/png", "PNG", "IMAGE");
        when(ocrParseEngineAdapter.parse(any())).thenReturn(successfulResult("mat_img", "IMAGE", "OCR_TEXT", "ocr-succeeded:1"));

        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(
                new ParseEngineAdapter.ParseExecutionRequest("parse_ocr", "proj_1", "AUTO", List.of(material), false)
        );

        assertThat(result.success()).isTrue();
        assertThat(result.summaryText()).contains("poi=0").contains("ocr=1").contains("tika=0");

        verify(ocrParseEngineAdapter).parse(argThat(request ->
                request.materials().size() == 1
                        && "mat_img".equals(request.materials().get(0).getId())
        ));
        verify(scannedPdfParseEngineAdapter, never()).parse(any());
        verify(tikaParseEngineAdapter, never()).parse(any());
        verify(poiParseEngineAdapter, never()).parse(any());
    }

    @Test
    void shouldFallbackUnsupportedImageTypesToTika() {
        MaterialEntity material = material("mat_gif", "scan.gif", "image/gif", "GIF", "IMAGE");
        when(tikaParseEngineAdapter.parse(any())).thenReturn(successfulResult("mat_gif", "IMAGE", "OCR_BLOCK", "tika-succeeded:1"));

        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(
                new ParseEngineAdapter.ParseExecutionRequest("parse_fallback", "proj_1", "AUTO", List.of(material), false)
        );

        assertThat(result.success()).isTrue();
        assertThat(result.summaryText()).contains("poi=0").contains("ocr=0").contains("tika=1");

        verify(tikaParseEngineAdapter).parse(any());
        verify(poiParseEngineAdapter, never()).parse(any());
        verify(ocrParseEngineAdapter, never()).parse(any());
        verify(scannedPdfParseEngineAdapter, never()).parse(any());
    }

    @Test
    void shouldRouteSupportedVideoToVideoPreprocessAdapter() {
        MaterialEntity material = material("mat_video", "lesson.mp4", "video/mp4", "VIDEO", "VIDEO");
        when(videoPreprocessParseEngineAdapter.parse(any())).thenReturn(successfulVideoResult("mat_video"));

        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(
                new ParseEngineAdapter.ParseExecutionRequest("parse_video", "proj_1", "AUTO", List.of(material), false)
        );

        assertThat(result.success()).isTrue();
        assertThat(result.totalFragments()).isEqualTo(0);
        assertThat(result.outputs()).hasSize(2);
        assertThat(result.summaryText()).contains("video=1").contains("tika=0").contains("poi=0").contains("ocr=0");

        verify(videoPreprocessParseEngineAdapter).parse(argThat(request ->
                request.materials().size() == 1
                        && "mat_video".equals(request.materials().get(0).getId())
        ));
        verify(tikaParseEngineAdapter, never()).parse(any());
        verify(poiParseEngineAdapter, never()).parse(any());
        verify(ocrParseEngineAdapter, never()).parse(any());
        verify(scannedPdfParseEngineAdapter, never()).parse(any());
    }

    private MaterialEntity material(String id,
                                    String originalFileName,
                                    String mimeType,
                                    String fileType,
                                    String materialType) {
        MaterialEntity material = new MaterialEntity();
        material.setId(id);
        material.setOriginalFileName(originalFileName);
        material.setStoragePath("mock://" + id);
        material.setMimeType(mimeType);
        material.setFileType(fileType);
        material.setMaterialType(materialType);
        return material;
    }

    private ParseEngineAdapter.ParseExecutionResult successfulResult(String materialId,
                                                                     String sourceType,
                                                                     String fragmentType,
                                                                     String summaryText) {
        String content = "parsed-" + materialId;
        return new ParseEngineAdapter.ParseExecutionResult(
                true,
                null,
                1,
                content.length(),
                1,
                0,
                summaryText,
                List.of(new ParseEngineAdapter.ParsedFragment(
                        materialId,
                        sourceType,
                        fragmentType,
                        1,
                        content,
                        content,
                        "{}",
                        Math.max(1, content.length() / 2)
                ))
        );
    }

    private ParseEngineAdapter.ParseExecutionResult successfulVideoResult(String materialId) {
        return new ParseEngineAdapter.ParseExecutionResult(
                true,
                null,
                0,
                0,
                1,
                0,
                "{\"type\":\"video-preprocess\",\"materials\":[{\"materialId\":\"" + materialId + "\",\"audioPath\":\"mock://audio.wav\",\"keyFrameCount\":1,\"keyFramePathPrefix\":\"mock://frames/\"}]}",
                List.of(
                        new ParseEngineAdapter.ParseOutput(materialId, "AUDIO", "mock://audio.wav", "audio/wav", 1, 12),
                        new ParseEngineAdapter.ParseOutput(materialId, "KEY_FRAME", "mock://frames/frame-001.png", "image/png", 1, null)
                ),
                List.of()
        );
    }
}
