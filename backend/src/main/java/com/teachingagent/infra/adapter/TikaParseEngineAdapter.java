package com.teachingagent.infra.adapter;

import com.teachingagent.fragment.enums.FragmentSourceType;
import com.teachingagent.fragment.enums.FragmentType;
import com.teachingagent.material.entity.MaterialEntity;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Component
@ConditionalOnExpression(
        "'${app.providers.parse-engine:stub}' == 'tika' " +
                "or '${app.providers.parse-engine:stub}' == 'router' " +
                "or '${app.providers.parse-engine:stub}' == 'hybrid'"
)
public class TikaParseEngineAdapter implements ParseEngineAdapter {

    private static final Logger log = LoggerFactory.getLogger(TikaParseEngineAdapter.class);

    private final ObjectStorageAdapter objectStorageAdapter;
    private final TikaAdapter tikaAdapter;

    public TikaParseEngineAdapter(ObjectStorageAdapter objectStorageAdapter, TikaAdapter tikaAdapter) {
        this.objectStorageAdapter = objectStorageAdapter;
        this.tikaAdapter = tikaAdapter;
    }

    @Override
    public ParseExecutionResult parse(ParseExecutionRequest request) {
        List<ParsedFragment> fragments = new ArrayList<>();
        int totalCharacters = 0;
        int succeededMaterials = 0;
        int failedMaterials = 0;
        int sequenceNo = 1;
        String firstErrorMessage = null;

        for (MaterialEntity material : request.materials()) {
            try {
                byte[] contentBytes = objectStorageAdapter.readObject(material.getStoragePath());
                String mimeType = tikaAdapter.detectMimeType(contentBytes, material.getOriginalFileName());
                String sourceType;
                List<String> paragraphs;
                List<String> anchors = new ArrayList<>();
                if (isPdf(material, mimeType)) {
                    sourceType = FragmentSourceType.PDF.name();
                    List<PdfPassage> passages = extractPdfPassages(contentBytes);
                    paragraphs = passages.stream().map(PdfPassage::text).toList();
                    for (PdfPassage passage : passages) {
                        anchors.add("{\"page\":" + passage.page() + ",\"paragraph\":" + passage.paragraph() + "}");
                    }
                } else {
                    TikaAdapter.ParseResult parseResult = tikaAdapter.parse(new ByteArrayInputStream(contentBytes), mimeType);
                    sourceType = normalizeSourceType(material, parseResult.mimeType());
                    paragraphs = splitIntoParagraphs(parseResult.text());
                }
                if (paragraphs.isEmpty()) {
                    failedMaterials++;
                    if (firstErrorMessage == null) {
                        firstErrorMessage = buildEmptyContentMessage(material, mimeType);
                    }
                    continue;
                }

                for (int paragraphIndex = 0; paragraphIndex < paragraphs.size(); paragraphIndex++) {
                    String paragraph = paragraphs.get(paragraphIndex);
                    fragments.add(new ParsedFragment(
                            material.getId(),
                            sourceType,
                            mapFragmentType(sourceType),
                            sequenceNo++,
                            paragraph,
                            summarize(paragraph),
                            anchors.isEmpty() ? anchorFor(sourceType, paragraphIndex + 1) : anchors.get(paragraphIndex),
                            tokenEstimate(paragraph)
                    ));
                    totalCharacters += paragraph.length();
                }
                succeededMaterials++;
            } catch (Exception ex) {
                failedMaterials++;
                if (firstErrorMessage == null) {
                    firstErrorMessage = summarizeFailure(material, ex);
                }
                log.warn("Tika parse failed for material {}", material.getId(), ex);
            }
        }

        boolean success = failedMaterials == 0 || !fragments.isEmpty();
        String errorMessage = success
                ? null
                : (firstErrorMessage == null || firstErrorMessage.isBlank()
                ? "Tika parser failed for all materials"
                : firstErrorMessage);
        return new ParseExecutionResult(
                success,
                errorMessage,
                fragments.size(),
                totalCharacters,
                succeededMaterials,
                failedMaterials,
                buildSummary(fragments),
                fragments
        );
    }

    @Override
    public String provider() {
        return "tika";
    }

    private List<String> splitIntoParagraphs(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        return java.util.Arrays.stream(text.split("\\R\\s*\\R"))
                .map(String::trim)
                .filter(part -> !part.isBlank())
                .toList();
    }

    /** One passage of a PDF: a paragraph (with any heading just above it) on a given page. */
    record PdfPassage(int page, int paragraph, String text) {
    }

    /** Short lines without closing punctuation (headings, labels) join the paragraph that follows them. */
    static final int HEADING_MAX_LENGTH = 100;
    /** Longer paragraphs are split at sentence ends so a passage stays a usable size for the model. */
    static final int PASSAGE_MAX_LENGTH = 1200;

    /**
     * Splits a text PDF into passages page by page, using PDFBox's paragraph detection (line spacing
     * and indentation). Lines of one paragraph are joined with spaces.
     */
    List<PdfPassage> extractPdfPassages(byte[] contentBytes) {
        try (PDDocument document = Loader.loadPDF(contentBytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            stripper.setParagraphStart("");
            stripper.setParagraphEnd("\n\n");
            List<PageText> raw = new ArrayList<>();
            for (int page = 1; page <= document.getNumberOfPages(); page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                for (String paragraph : splitIntoParagraphs(stripper.getText(document))) {
                    String text = normalizePdfText(paragraph);
                    if (!text.isBlank()) {
                        raw.add(new PageText(page, text));
                    }
                }
            }
            List<PdfPassage> passages = new ArrayList<>();
            int lastPage = 0;
            int paragraph = 0;
            for (PageText merged : merge(raw)) {
                paragraph = merged.page() == lastPage ? paragraph : 0;
                lastPage = merged.page();
                for (String part : splitLong(merged.text())) {
                    passages.add(new PdfPassage(merged.page(), ++paragraph, part));
                }
            }
            return passages;
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to extract text from PDF via PDFBox", ex);
        }
    }

    private record PageText(int page, String text) {
    }

    /**
     * PDFBox starts a new paragraph whenever indentation changes, which cuts code listings apart and
     * leaves headings on their own. Code lines are joined back onto the code before them (also across
     * a page break), and headings onto the paragraph after them.
     */
    static List<String> mergeParagraphs(List<String> paragraphs) {
        return merge(paragraphs.stream().map(text -> new PageText(1, text)).toList()).stream()
                .map(PageText::text)
                .toList();
    }

    private static List<PageText> merge(List<PageText> paragraphs) {
        List<PageText> merged = new ArrayList<>();
        PageText pending = null;
        for (PageText paragraph : paragraphs) {
            if (pending == null && !merged.isEmpty() && (openBraces(merged.get(merged.size() - 1).text()) > 0
                    || isCode(paragraph.text()) && isCode(merged.get(merged.size() - 1).text()))) {
                PageText previous = merged.remove(merged.size() - 1);
                merged.add(new PageText(previous.page(), previous.text() + " " + paragraph.text()));
                continue;
            }
            pending = pending == null ? paragraph : new PageText(pending.page(), pending.text() + " " + paragraph.text());
            if (!isHeading(paragraph.text())) {
                merged.add(pending);
                pending = null;
            }
        }
        if (pending != null) {
            merged.add(pending);
        }
        return merged;
    }

    private static boolean isHeading(String paragraph) {
        return paragraph.length() <= HEADING_MAX_LENGTH && !isCode(paragraph)
                && !paragraph.matches(".*[.!?:;。！？：；]$");
    }

    /** Braces opened and not yet closed, e.g. a code block cut at an indentation change. */
    private static int openBraces(String text) {
        int open = 0;
        for (char c : text.toCharArray()) {
            if (c == '{') {
                open++;
            } else if (c == '}') {
                open = Math.max(0, open - 1);
            }
        }
        return open;
    }

    /** A line of a code listing: ends with ; { or }, or starts with a closing bracket. */
    private static boolean isCode(String paragraph) {
        return paragraph.matches(".*[;{}]$") || paragraph.matches("^[})\\]].*");
    }

    private static List<String> splitLong(String text) {
        if (text.length() <= PASSAGE_MAX_LENGTH) {
            return List.of(text);
        }
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String sentence : text.split("(?<=[.!?。！？])\\s+")) {
            if (!current.isEmpty() && current.length() + sentence.length() + 1 > PASSAGE_MAX_LENGTH) {
                parts.add(current.toString());
                current.setLength(0);
            }
            if (!current.isEmpty()) {
                current.append(' ');
            }
            current.append(sentence);
        }
        if (!current.isEmpty()) {
            parts.add(current.toString());
        }
        return parts;
    }

    private String summarize(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= 80 ? text : text.substring(0, 80);
    }

    private int tokenEstimate(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        return Math.max(1, text.length() / 2);
    }

    private String buildSummary(List<ParsedFragment> fragments) {
        if (fragments.isEmpty()) {
            return "tika-empty";
        }
        return "tika-succeeded:" + fragments.size();
    }

    private boolean isPdf(MaterialEntity material, String mimeType) {
        if (mimeType != null && !mimeType.isBlank()) {
            return "application/pdf".equalsIgnoreCase(mimeType);
        }
        if (material == null) {
            return false;
        }
        return hasPdfExtension(material.getOriginalFileName())
                || hasPdfExtension(material.getFileName());
    }

    private boolean hasPdfExtension(String fileName) {
        return fileName != null && fileName.toLowerCase().endsWith(".pdf");
    }

    private String normalizePdfText(String extractedText) {
        if (extractedText == null) {
            return "";
        }
        return extractedText
                .replace('\u0000', ' ')
                .replaceAll("\\s+", " ")
                .trim();
    }

    private String buildEmptyContentMessage(MaterialEntity material, String mimeType) {
        if (isPdf(material, mimeType)) {
            return "PDF does not contain extractable text";
        }
        return "Tika extracted no usable text";
    }

    private String summarizeFailure(MaterialEntity material, Exception ex) {
        String message = ex == null ? null : ex.getMessage();
        if (message == null || message.isBlank()) {
            return isPdf(material, null) ? "PDF text extraction failed" : "Tika parse failed";
        }
        return message.length() <= 240 ? message : message.substring(0, 240);
    }

    private String normalizeSourceType(MaterialEntity material, String mimeType) {
        String raw = material.getMaterialType();
        if (raw == null || raw.isBlank()) {
            raw = material.getFileType();
        }
        if (raw == null || raw.isBlank()) {
            raw = mapMimeTypeToSourceType(mimeType);
        }
        if (raw == null || raw.isBlank()) {
            return FragmentSourceType.PDF.name();
        }
        try {
            return FragmentSourceType.valueOf(raw).name();
        } catch (IllegalArgumentException ex) {
            return mapMimeTypeToSourceType(mimeType);
        }
    }

    private String mapMimeTypeToSourceType(String mimeType) {
        if (mimeType == null || mimeType.isBlank()) {
            return FragmentSourceType.PDF.name();
        }
        if ("application/vnd.openxmlformats-officedocument.wordprocessingml.document".equalsIgnoreCase(mimeType)) {
            return FragmentSourceType.DOCX.name();
        }
        if ("application/vnd.openxmlformats-officedocument.presentationml.presentation".equalsIgnoreCase(mimeType)) {
            return FragmentSourceType.PPTX.name();
        }
        if (mimeType.startsWith("image/")) {
            return FragmentSourceType.IMAGE.name();
        }
        if (mimeType.startsWith("audio/")) {
            return FragmentSourceType.AUDIO.name();
        }
        if (mimeType.startsWith("video/")) {
            return FragmentSourceType.VIDEO.name();
        }
        return FragmentSourceType.PDF.name();
    }

    private String mapFragmentType(String sourceType) {
        return switch (sourceType) {
            case "DOCX" -> FragmentType.HEADING.name();
            case "PPTX" -> FragmentType.SLIDE_BLOCK.name();
            case "IMAGE" -> FragmentType.OCR_BLOCK.name();
            case "AUDIO", "VIDEO" -> FragmentType.TRANSCRIPT_SEGMENT.name();
            default -> FragmentType.PARAGRAPH.name();
        };
    }

    private String anchorFor(String sourceType, int index) {
        return switch (sourceType) {
            case "DOCX" -> "{\"headingLevel\":2,\"paragraph\":" + index + "}";
            case "PPTX" -> "{\"slide\":1,\"block\":" + index + "}";
            case "IMAGE" -> "{\"block\":" + index + "}";
            case "AUDIO", "VIDEO" -> "{\"startMs\":" + ((index - 1) * 3000) + ",\"endMs\":" + (index * 3000) + "}";
            default -> "{\"page\":1,\"paragraph\":" + index + "}";
        };
    }
}
