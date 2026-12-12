package com.teachingagent.course;

import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;

record SemesterGoalImport(String name, String text) {

    private static final int MAX_TEXT_LENGTH = 40_000;
    private static final long MAX_FILE_BYTES = 20L * 1024 * 1024;

    static SemesterGoalImport read(String pasted, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return checked("Pasted outline", pasted);
        }
        if (pasted != null && !pasted.isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Choose either a file or pasted outline text.");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new AppException(ErrorCode.PAYLOAD_TOO_LARGE, "Choose a file up to 20 MB.");
        }
        String filename = Objects.toString(file.getOriginalFilename(), "outline")
                .replace('\\', '/');
        filename = filename.substring(filename.lastIndexOf('/') + 1);
        if (filename.length() > 255) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Use a shorter filename.");
        }
        String lower = filename.toLowerCase(Locale.ROOT);
        try {
            if (lower.endsWith(".pdf")) {
                try (var document = Loader.loadPDF(file.getBytes())) {
                    if (document.getNumberOfPages() > 100) {
                        throw new AppException(ErrorCode.PAYLOAD_TOO_LARGE, "Choose a PDF with up to 100 pages.");
                    }
                    var stripper = new PDFTextStripper();
                    stripper.setSortByPosition(true);
                    return checked(filename, stripper.getText(document));
                }
            }
            if (lower.endsWith(".docx")) {
                try (var input = file.getInputStream();
                     var document = new XWPFDocument(input);
                     var extractor = new XWPFWordExtractor(document)) {
                    return checked(filename, extractor.getText());
                }
            }
            if (lower.endsWith(".txt") || lower.endsWith(".md")) {
                String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(file.getBytes())).toString();
                return checked(filename, text);
            }
        } catch (AppException ex) {
            throw ex;
        } catch (IOException | RuntimeException ex) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Could not read the file. Try pasting the outline text.");
        }
        throw new AppException(ErrorCode.UNSUPPORTED_MEDIA_TYPE, "Upload a text PDF, DOCX, TXT, or Markdown file.");
    }

    private static SemesterGoalImport checked(String name, String text) {
        String cleaned = text == null ? "" : text.replace("\uFEFF", "").replace("\u0000", "").strip();
        if (cleaned.isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "No readable text found. Upload a text document or paste the outline.");
        }
        if (cleaned.length() > MAX_TEXT_LENGTH) {
            throw new AppException(ErrorCode.PAYLOAD_TOO_LARGE, "The outline exceeds 40,000 characters. Import the semester goals and schedule.");
        }
        return new SemesterGoalImport(name, cleaned);
    }
}
