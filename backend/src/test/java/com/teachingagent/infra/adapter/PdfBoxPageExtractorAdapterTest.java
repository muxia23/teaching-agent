package com.teachingagent.infra.adapter;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

class PdfBoxPageExtractorAdapterTest {

    static {
        System.setProperty("java.awt.headless", "true");
    }

    private final PdfBoxPageExtractorAdapter adapter = new PdfBoxPageExtractorAdapter();

    @Test
    void shouldTreatTextPdfAsNonScannedAndRenderPageImage() throws Exception {
        byte[] pdfBytes = createTextPdf("Hello text PDF");

        assertThat(adapter.getPageCount(pdfBytes)).isEqualTo(1);
        assertThat(adapter.isScannedPdf(pdfBytes)).isFalse();

        byte[] rendered = adapter.renderPageToImage(pdfBytes, 1);
        assertThat(rendered).isNotEmpty();
        assertThat(ImageIO.read(new ByteArrayInputStream(rendered))).isNotNull();
    }

    @Test
    void shouldTreatImageOnlyPdfAsScanned() throws Exception {
        byte[] pdfBytes = createScannedPdfImage("OCR PAGE");

        assertThat(adapter.getPageCount(pdfBytes)).isEqualTo(1);
        assertThat(adapter.isScannedPdf(pdfBytes)).isTrue();
        assertThat(adapter.renderPageToImage(pdfBytes, 1)).isNotEmpty();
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

    private byte[] createScannedPdfImage(String text) throws IOException {
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);

            BufferedImage image = new BufferedImage(640, 320, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = image.createGraphics();
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
            graphics.setColor(Color.BLACK);
            graphics.fillRect(80, 120, Math.max(120, text.length() * 8), 24);
            graphics.fillRect(80, 170, Math.max(160, text.length() * 10), 24);
            graphics.dispose();

            PDImageXObject pdImage = LosslessFactory.createFromImage(document, image);
            try (PDPageContentStream contentStream = new PDPageContentStream(document, page)) {
                contentStream.drawImage(pdImage, 40, 320, 520, 260);
            }
            document.save(outputStream);
            return outputStream.toByteArray();
        }
    }
}
