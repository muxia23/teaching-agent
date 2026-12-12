package com.teachingagent.infra.adapter;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "app.providers", name = "pdf-extractor", havingValue = "stub", matchIfMissing = true)
public class StubPdfPageExtractorAdapter implements PdfPageExtractorAdapter {

    @Override
    public int getPageCount(byte[] pdfBytes) {
        throw new UnsupportedOperationException("PDF page extraction is not enabled. Set app.providers.pdf-extractor=pdfbox.");
    }

    @Override
    public byte[] renderPageToImage(byte[] pdfBytes, int pageIndex) {
        throw new UnsupportedOperationException("PDF page rendering is not enabled. Set app.providers.pdf-extractor=pdfbox.");
    }

    @Override
    public boolean isScannedPdf(byte[] pdfBytes) {
        return false;
    }
}
