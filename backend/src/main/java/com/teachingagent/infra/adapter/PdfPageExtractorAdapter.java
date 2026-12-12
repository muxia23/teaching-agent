package com.teachingagent.infra.adapter;

import java.io.InputStream;

public interface PdfPageExtractorAdapter {

    int getPageCount(byte[] pdfBytes);

    default int getPageCount(InputStream pdfStream) {
        throw new UnsupportedOperationException("Stream-based page count not implemented");
    }

    byte[] renderPageToImage(byte[] pdfBytes, int pageIndex);

    default byte[] renderPageToImage(InputStream pdfStream, int pageIndex) {
        throw new UnsupportedOperationException("Stream-based render not implemented");
    }

    boolean isScannedPdf(byte[] pdfBytes);

    default boolean isScannedPdf(InputStream pdfStream) {
        throw new UnsupportedOperationException("Stream-based scanned PDF detection not implemented");
    }

    default String provider() {
        return "stub";
    }
}
