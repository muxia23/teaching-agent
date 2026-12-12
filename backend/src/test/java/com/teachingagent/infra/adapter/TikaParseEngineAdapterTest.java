package com.teachingagent.infra.adapter;

import com.teachingagent.material.entity.MaterialEntity;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TikaParseEngineAdapterTest {

    @Mock
    private ObjectStorageAdapter objectStorageAdapter;
    @Mock
    private TikaAdapter tikaAdapter;

    @Test
    void shouldParsePdfViaPdfBoxInsteadOfTikaPdfModule() throws Exception {
        TikaParseEngineAdapter adapter = new TikaParseEngineAdapter(objectStorageAdapter, tikaAdapter);
        MaterialEntity material = pdfMaterial("storage/pdf-text", "lesson.pdf");
        byte[] pdfBytes = createTextPdf("PDF text from PDFBox route");
        when(objectStorageAdapter.readObject("storage/pdf-text")).thenReturn(pdfBytes);
        when(tikaAdapter.detectMimeType(pdfBytes, "lesson.pdf")).thenReturn("application/pdf");

        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(new ParseEngineAdapter.ParseExecutionRequest(
                "pj_test",
                "proj_test",
                "FULL",
                java.util.List.of(material),
                false
        ));

        assertThat(result.success()).isTrue();
        assertThat(result.fragments()).hasSize(1);
        assertThat(result.fragments().get(0).contentText()).contains("PDF text from PDFBox route");
        verify(tikaAdapter, never()).parse(any(), anyString());
    }

    @Test
    void shouldSplitPdfIntoParagraphPassagesWithPageAnchors() throws Exception {
        TikaParseEngineAdapter adapter = new TikaParseEngineAdapter(objectStorageAdapter, tikaAdapter);
        MaterialEntity material = pdfMaterial("storage/pdf-lecture", "lecture.pdf");
        String filler = "Search starts at the root and moves left or right at every node, "
                + "so the number of comparisons equals the length of one root-to-leaf path. ";
        byte[] pdfBytes = createPdf(java.util.List.of(
                java.util.List.of(
                        java.util.List.of("1. Definition"),
                        java.util.List.of("A binary search tree keeps smaller keys on the left", "and larger keys on the right of every node."),
                        java.util.List.of("2. Search"),
                        java.util.List.of(filler.substring(0, 66), filler.substring(66), "This is why the height decides the cost.")),
                java.util.List.of(
                        java.util.List.of("3. Deletion"),
                        java.util.List.of("A node with two children is replaced by its in-order successor.",
                                "The successor has at most one child, so deleting it is easy."))));
        when(objectStorageAdapter.readObject("storage/pdf-lecture")).thenReturn(pdfBytes);
        when(tikaAdapter.detectMimeType(pdfBytes, "lecture.pdf")).thenReturn("application/pdf");

        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(new ParseEngineAdapter.ParseExecutionRequest(
                "pj_test", "proj_test", "FULL", java.util.List.of(material), false));

        assertThat(result.success()).isTrue();
        var fragments = result.fragments();
        assertThat(fragments).hasSize(3);
        // headings travel with the paragraph that follows them
        assertThat(fragments.get(0).contentText()).startsWith("1. Definition").contains("larger keys on the right");
        assertThat(fragments.get(1).contentText()).startsWith("2. Search").contains("height decides the cost");
        assertThat(fragments.get(2).contentText()).startsWith("3. Deletion").contains("in-order successor");
        // lines of one paragraph are joined with single spaces
        assertThat(fragments.get(0).contentText()).doesNotContain("\n").contains("left and larger");
        assertThat(fragments.get(0).anchorJson()).contains("\"page\":1");
        assertThat(fragments.get(2).anchorJson()).contains("\"page\":2");
    }

    @Test
    void shouldKeepCodeListingsTogetherAndHeadingsWithTheirText() {
        var merged = TikaParseEngineAdapter.mergeParagraphs(java.util.List.of(
                "2. Search",
                "Start at the root and go left or right.",
                "Node search(Node n, int key) {",
                "while (n != null)",
                "n = n.left;",
                "return n;",
                "}",
                "3. Insertion",
                "Insertion follows the same path."));
        assertThat(merged).containsExactly(
                "2. Search Start at the root and go left or right.",
                "Node search(Node n, int key) { while (n != null) n = n.left; return n; }",
                "3. Insertion Insertion follows the same path.");
    }

    @Test
    void shouldReturnClearFailureWhenPdfIsMalformed() {
        TikaParseEngineAdapter adapter = new TikaParseEngineAdapter(objectStorageAdapter, tikaAdapter);
        MaterialEntity material = pdfMaterial("storage/broken-pdf", "broken.pdf");
        byte[] brokenPdfBytes = "not-a-real-pdf".getBytes();
        when(objectStorageAdapter.readObject("storage/broken-pdf")).thenReturn(brokenPdfBytes);
        when(tikaAdapter.detectMimeType(brokenPdfBytes, "broken.pdf")).thenReturn("application/pdf");

        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(new ParseEngineAdapter.ParseExecutionRequest(
                "pj_test",
                "proj_test",
                "FULL",
                java.util.List.of(material),
                false
        ));

        assertThat(result.success()).isFalse();
        assertThat(result.errorMessage()).contains("Failed to extract text from PDF via PDFBox");
        verify(tikaAdapter, never()).parse(any(), anyString());
    }

    private MaterialEntity pdfMaterial(String storagePath, String fileName) {
        MaterialEntity material = new MaterialEntity();
        material.setId("mat_test");
        material.setProjectId("proj_test");
        material.setStoragePath(storagePath);
        material.setOriginalFileName(fileName);
        material.setFileName(fileName);
        material.setMimeType("application/pdf");
        material.setMaterialType("PDF");
        material.setFileType("PDF");
        return material;
    }

    /** pages -> paragraphs -> lines; paragraphs are separated by a larger vertical gap, like real documents. */
    private byte[] createPdf(java.util.List<java.util.List<java.util.List<String>>> pages) throws IOException {
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            for (var paragraphs : pages) {
                PDPage page = new PDPage(PDRectangle.A4);
                document.addPage(page);
                try (PDPageContentStream contentStream = new PDPageContentStream(document, page)) {
                    float y = 760;
                    for (var paragraph : paragraphs) {
                        for (String line : paragraph) {
                            contentStream.beginText();
                            contentStream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                            contentStream.newLineAtOffset(72, y);
                            contentStream.showText(line);
                            contentStream.endText();
                            y -= 14;
                        }
                        y -= 16;
                    }
                }
            }
            document.save(outputStream);
            return outputStream.toByteArray();
        }
    }

    private byte[] createTextPdf(String text) throws IOException {
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            try (PDPageContentStream contentStream = new PDPageContentStream(document, page)) {
                contentStream.beginText();
                contentStream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 14);
                contentStream.newLineAtOffset(72, 720);
                contentStream.showText(text);
                contentStream.endText();
            }
            document.save(outputStream);
            return outputStream.toByteArray();
        }
    }
}
