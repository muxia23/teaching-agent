package com.teachingagent.infra.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.material.entity.MaterialEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ScannedPdfParseEngineAdapterTest {

    @Mock
    private ObjectStorageAdapter objectStorageAdapter;
    @Mock
    private PdfPageExtractorAdapter pdfPageExtractorAdapter;
    @Mock
    private OcrAdapter ocrAdapter;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shouldConvertScannedPdfPagesIntoParsedFragments() throws Exception {
        MaterialEntity material = material("mat_pdf", "scan.pdf");
        when(objectStorageAdapter.readObject(material.getStoragePath())).thenReturn(new byte[] {1, 2, 3});
        when(pdfPageExtractorAdapter.getPageCount(any(byte[].class))).thenReturn(2);
        when(pdfPageExtractorAdapter.renderPageToImage(any(byte[].class), eq(1))).thenReturn(new byte[] {10});
        when(pdfPageExtractorAdapter.renderPageToImage(any(byte[].class), eq(2))).thenReturn(new byte[] {20});
        when(ocrAdapter.recognize(any(), eq("scan-page-1.png"))).thenReturn(new OcrAdapter.OcrResult(
                "PAGE ONE",
                List.of(
                        block(1, "PAGE ONE", 10, 20, 100, 24, 0.98),
                        block(2, "SECOND BLOCK", 12, 60, 120, 26, 0.95)
                )
        ));
        when(ocrAdapter.recognize(any(), eq("scan-page-2.png"))).thenReturn(new OcrAdapter.OcrResult(
                "PAGE TWO",
                List.of(block(1, "PAGE TWO", 8, 16, 96, 22, 0.96))
        ));

        ScannedPdfParseEngineAdapter adapter = new ScannedPdfParseEngineAdapter(
                objectStorageAdapter,
                pdfPageExtractorAdapter,
                ocrAdapter,
                objectMapper
        );

        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(
                new ParseEngineAdapter.ParseExecutionRequest("parse_scan_pdf", "proj_1", "AUTO", List.of(material), false)
        );

        assertThat(result.success()).isTrue();
        assertThat(result.succeededMaterials()).isEqualTo(1);
        assertThat(result.failedMaterials()).isEqualTo(0);
        assertThat(result.totalFragments()).isEqualTo(3);
        assertThat(result.fragments()).extracting(ParseEngineAdapter.ParsedFragment::sourceType).containsOnly("PDF");
        assertThat(result.fragments()).extracting(ParseEngineAdapter.ParsedFragment::fragmentType).containsOnly("OCR_TEXT");
        assertThat(result.fragments()).extracting(ParseEngineAdapter.ParsedFragment::sequenceNo).containsExactly(1, 2, 3);

        JsonNode firstAnchor = objectMapper.readTree(result.fragments().get(0).anchorJson());
        assertThat(firstAnchor.path("elementType").asText()).isEqualTo("ocr_block");
        assertThat(firstAnchor.path("page").asInt()).isEqualTo(1);
        assertThat(firstAnchor.path("pageIndex").asInt()).isEqualTo(1);
        assertThat(firstAnchor.path("blockIndex").asInt()).isEqualTo(1);
        assertThat(firstAnchor.path("orderIndex").asInt()).isEqualTo(1);

        JsonNode lastAnchor = objectMapper.readTree(result.fragments().get(2).anchorJson());
        assertThat(lastAnchor.path("page").asInt()).isEqualTo(2);
        assertThat(lastAnchor.path("pageIndex").asInt()).isEqualTo(2);
        assertThat(lastAnchor.path("blockIndex").asInt()).isEqualTo(1);
        assertThat(lastAnchor.path("orderIndex").asInt()).isEqualTo(3);
        assertThat(lastAnchor.path("bbox").path("width").asInt()).isEqualTo(96);

        verify(pdfPageExtractorAdapter).getPageCount(any(byte[].class));
        verify(pdfPageExtractorAdapter).renderPageToImage(any(byte[].class), eq(1));
        verify(pdfPageExtractorAdapter).renderPageToImage(any(byte[].class), eq(2));
    }

    @Test
    void shouldFailWholeMaterialWhenAnyPdfPageReturnsNoOcrBlocks() {
        MaterialEntity material = material("mat_pdf", "scan.pdf");
        when(objectStorageAdapter.readObject(material.getStoragePath())).thenReturn(new byte[] {1, 2, 3});
        when(pdfPageExtractorAdapter.getPageCount(any(byte[].class))).thenReturn(2);
        when(pdfPageExtractorAdapter.renderPageToImage(any(byte[].class), anyInt())).thenReturn(new byte[] {10});
        when(ocrAdapter.recognize(any(), eq("scan-page-1.png"))).thenReturn(new OcrAdapter.OcrResult(
                "PAGE ONE",
                List.of(block(1, "PAGE ONE", 10, 20, 100, 24, 0.98))
        ));
        when(ocrAdapter.recognize(any(), eq("scan-page-2.png"))).thenReturn(new OcrAdapter.OcrResult("", List.of()));

        ScannedPdfParseEngineAdapter adapter = new ScannedPdfParseEngineAdapter(
                objectStorageAdapter,
                pdfPageExtractorAdapter,
                ocrAdapter,
                objectMapper
        );

        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(
                new ParseEngineAdapter.ParseExecutionRequest("parse_scan_pdf_fail", "proj_1", "AUTO", List.of(material), false)
        );

        assertThat(result.success()).isFalse();
        assertThat(result.failedMaterials()).isEqualTo(1);
        assertThat(result.succeededMaterials()).isEqualTo(0);
        assertThat(result.totalFragments()).isEqualTo(0);
        assertThat(result.errorMessage()).contains("page 2");
    }

    private MaterialEntity material(String id, String originalFileName) {
        MaterialEntity material = new MaterialEntity();
        material.setId(id);
        material.setStoragePath("mock://" + id);
        material.setOriginalFileName(originalFileName);
        material.setMimeType("application/pdf");
        material.setFileType("PDF");
        material.setMaterialType("PDF");
        return material;
    }

    private OcrAdapter.OcrBlock block(int blockIndex,
                                      String text,
                                      int x,
                                      int y,
                                      int width,
                                      int height,
                                      double confidence) {
        return new OcrAdapter.OcrBlock(
                blockIndex,
                text,
                new OcrAdapter.BoundingBox(x, y, width, height),
                List.of(
                        new OcrAdapter.Point(x, y),
                        new OcrAdapter.Point(x + width, y),
                        new OcrAdapter.Point(x + width, y + height),
                        new OcrAdapter.Point(x, y + height)
                ),
                confidence
        );
    }
}
