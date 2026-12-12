package com.teachingagent.infra.adapter;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

@Component
@ConditionalOnProperty(prefix = "app.providers", name = "pdf-extractor", havingValue = "pdfbox")
public class PdfBoxPageExtractorAdapter implements PdfPageExtractorAdapter {

    private static final float DEFAULT_RENDER_DPI = 144f;

    @Override
    public int getPageCount(byte[] pdfBytes) {
        try (PDDocument document = loadDocument(pdfBytes)) {
            return document.getNumberOfPages();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read PDF page count via PDFBox", ex);
        }
    }

    @Override
    public int getPageCount(InputStream pdfStream) {
        try (PDDocument document = loadDocument(pdfStream)) {
            return document.getNumberOfPages();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read PDF page count via PDFBox", ex);
        }
    }

    @Override
    public byte[] renderPageToImage(byte[] pdfBytes, int pageIndex) {
        if (pageIndex < 1) {
            throw new IllegalArgumentException("PDF pageIndex must start from 1");
        }
        try (PDDocument document = loadDocument(pdfBytes);
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            int zeroBasedPageIndex = pageIndex - 1;
            if (zeroBasedPageIndex >= document.getNumberOfPages()) {
                throw new IllegalArgumentException("PDF pageIndex out of range: " + pageIndex);
            }
            BufferedImage image = new PDFRenderer(document)
                    .renderImageWithDPI(zeroBasedPageIndex, DEFAULT_RENDER_DPI, ImageType.RGB);
            if (!ImageIO.write(image, "png", outputStream)) {
                throw new IllegalStateException("Failed to encode rendered PDF page as PNG");
            }
            return outputStream.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to render PDF page " + pageIndex + " via PDFBox", ex);
        }
    }

    @Override
    public byte[] renderPageToImage(InputStream pdfStream, int pageIndex) {
        if (pageIndex < 1) {
            throw new IllegalArgumentException("PDF pageIndex must start from 1");
        }
        try (PDDocument document = loadDocument(pdfStream);
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            int zeroBasedPageIndex = pageIndex - 1;
            if (zeroBasedPageIndex >= document.getNumberOfPages()) {
                throw new IllegalArgumentException("PDF pageIndex out of range: " + pageIndex);
            }
            BufferedImage image = new PDFRenderer(document)
                    .renderImageWithDPI(zeroBasedPageIndex, DEFAULT_RENDER_DPI, ImageType.RGB);
            if (!ImageIO.write(image, "png", outputStream)) {
                throw new IllegalStateException("Failed to encode rendered PDF page as PNG");
            }
            return outputStream.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to render PDF page " + pageIndex + " via PDFBox", ex);
        }
    }

    @Override
    public boolean isScannedPdf(byte[] pdfBytes) {
        try (PDDocument document = loadDocument(pdfBytes)) {
            if (document.getNumberOfPages() == 0) {
                return false;
            }
            PDFTextStripper textStripper = new PDFTextStripper();
            textStripper.setSortByPosition(true);
            String extractedText = textStripper.getText(document);
            return normalizeText(extractedText).isBlank();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to inspect PDF text layer via PDFBox", ex);
        }
    }

    @Override
    public boolean isScannedPdf(InputStream pdfStream) {
        try (PDDocument document = loadDocument(pdfStream)) {
            if (document.getNumberOfPages() == 0) {
                return false;
            }
            PDFTextStripper textStripper = new PDFTextStripper();
            textStripper.setSortByPosition(true);
            String extractedText = textStripper.getText(document);
            return normalizeText(extractedText).isBlank();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to inspect PDF text layer via PDFBox", ex);
        }
    }

    @Override
    public String provider() {
        return "pdfbox";
    }

    private PDDocument loadDocument(byte[] pdfBytes) throws IOException {
        if (pdfBytes == null || pdfBytes.length == 0) {
            throw new IllegalArgumentException("PDF bytes are empty");
        }
        return Loader.loadPDF(pdfBytes);
    }

    private PDDocument loadDocument(InputStream pdfStream) throws IOException {
        if (pdfStream == null) {
            throw new IllegalArgumentException("PDF stream is null");
        }
        return Loader.loadPDF(pdfStream.readAllBytes());
    }

    private String normalizeText(String extractedText) {
        if (extractedText == null) {
            return "";
        }
        return extractedText
                .replace('\u0000', ' ')
                .replaceAll("\\s+", " ")
                .trim();
    }
}
