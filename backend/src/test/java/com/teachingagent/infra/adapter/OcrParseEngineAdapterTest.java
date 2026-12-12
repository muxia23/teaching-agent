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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OcrParseEngineAdapterTest {

    @Mock
    private ObjectStorageAdapter objectStorageAdapter;
    @Mock
    private OcrAdapter ocrAdapter;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shouldConvertOcrBlocksIntoParsedFragments() throws Exception {
        MaterialEntity material = new MaterialEntity();
        material.setId("mat_img");
        material.setStoragePath("mock://img/lesson.png");
        material.setOriginalFileName("lesson.png");
        material.setMimeType("image/png");
        material.setFileType("PNG");
        material.setMaterialType("IMAGE");

        when(objectStorageAdapter.readObject(material.getStoragePath())).thenReturn(new byte[] {1, 2, 3});
        when(ocrAdapter.recognize(any(), eq("lesson.png"))).thenReturn(new OcrAdapter.OcrResult(
                "JAVA OCR\nBLOCK TWO",
                List.of(
                        new OcrAdapter.OcrBlock(
                                1,
                                "JAVA OCR",
                                new OcrAdapter.BoundingBox(10, 20, 120, 24),
                                List.of(
                                        new OcrAdapter.Point(10, 20),
                                        new OcrAdapter.Point(130, 20),
                                        new OcrAdapter.Point(130, 44),
                                        new OcrAdapter.Point(10, 44)
                                ),
                                0.99
                        ),
                        new OcrAdapter.OcrBlock(
                                2,
                                "BLOCK TWO",
                                new OcrAdapter.BoundingBox(12, 60, 140, 26),
                                List.of(
                                        new OcrAdapter.Point(12, 60),
                                        new OcrAdapter.Point(152, 60),
                                        new OcrAdapter.Point(152, 86),
                                        new OcrAdapter.Point(12, 86)
                                ),
                                0.95
                        )
                )
        ));

        OcrParseEngineAdapter adapter = new OcrParseEngineAdapter(objectStorageAdapter, ocrAdapter, objectMapper);
        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(
                new ParseEngineAdapter.ParseExecutionRequest("parse_img", "proj_1", "AUTO", List.of(material), false)
        );

        assertThat(result.success()).isTrue();
        assertThat(result.succeededMaterials()).isEqualTo(1);
        assertThat(result.failedMaterials()).isEqualTo(0);
        assertThat(result.totalFragments()).isEqualTo(2);
        assertThat(result.fragments()).extracting(ParseEngineAdapter.ParsedFragment::sourceType).containsOnly("IMAGE");
        assertThat(result.fragments()).extracting(ParseEngineAdapter.ParsedFragment::fragmentType).containsOnly("OCR_TEXT");
        assertThat(result.fragments()).extracting(ParseEngineAdapter.ParsedFragment::sequenceNo).containsExactly(1, 2);

        JsonNode firstAnchor = objectMapper.readTree(result.fragments().get(0).anchorJson());
        assertThat(firstAnchor.path("elementType").asText()).isEqualTo("ocr_block");
        assertThat(firstAnchor.path("blockIndex").asInt()).isEqualTo(1);
        assertThat(firstAnchor.path("imageIndex").asInt()).isEqualTo(1);
        assertThat(firstAnchor.path("orderIndex").asInt()).isEqualTo(1);
        assertThat(firstAnchor.path("bbox").path("width").asInt()).isEqualTo(120);
        assertThat(firstAnchor.path("bbox").path("height").asInt()).isEqualTo(24);
        assertThat(firstAnchor.path("coordinates").size()).isEqualTo(4);
    }

    @Test
    void shouldRejectNonImageMaterialsInOcrMode() {
        MaterialEntity material = new MaterialEntity();
        material.setId("mat_pdf");
        material.setStoragePath("mock://pdf/lesson.pdf");
        material.setOriginalFileName("lesson.pdf");
        material.setMimeType("application/pdf");
        material.setFileType("PDF");
        material.setMaterialType("PDF");

        OcrParseEngineAdapter adapter = new OcrParseEngineAdapter(objectStorageAdapter, ocrAdapter, objectMapper);
        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(
                new ParseEngineAdapter.ParseExecutionRequest("parse_pdf", "proj_1", "AUTO", List.of(material), false)
        );

        assertThat(result.success()).isFalse();
        assertThat(result.failedMaterials()).isEqualTo(1);
        assertThat(result.totalFragments()).isEqualTo(0);
        assertThat(result.errorMessage()).contains("png/jpg/jpeg");
        verify(objectStorageAdapter, never()).readObject(any());
        verify(ocrAdapter, never()).recognize(any(), any());
    }
}
