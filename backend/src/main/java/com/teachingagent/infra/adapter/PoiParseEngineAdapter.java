package com.teachingagent.infra.adapter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.fragment.enums.FragmentSourceType;
import com.teachingagent.fragment.enums.FragmentType;
import com.teachingagent.material.entity.MaterialEntity;
import org.apache.poi.sl.usermodel.Placeholder;
import org.apache.poi.sl.usermodel.TextShape;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFNotes;
import org.apache.poi.xslf.usermodel.XSLFShape;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.apache.poi.xslf.usermodel.XSLFTableCell;
import org.apache.poi.xslf.usermodel.XSLFTableRow;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFStyle;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.tika.Tika;
import org.apache.tika.exception.TikaException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
@ConditionalOnExpression(
        "'${app.providers.parse-engine:stub}' == 'poi' " +
                "or '${app.providers.parse-engine:stub}' == 'router' " +
                "or '${app.providers.parse-engine:stub}' == 'hybrid'"
)
public class PoiParseEngineAdapter implements ParseEngineAdapter {

    private static final Logger log = LoggerFactory.getLogger(PoiParseEngineAdapter.class);
    private static final Pattern HEADING_LEVEL_PATTERN = Pattern.compile("(heading|title|标题)\\s*([1-9])", Pattern.CASE_INSENSITIVE);
    private static final Pattern ANY_DIGIT_PATTERN = Pattern.compile("([1-9])");
    private static final Pattern ORDERED_LIST_PREFIX_PATTERN = Pattern.compile("^\\s*(?:\\(?\\d+[.)]|（\\d+）|\\d+[、．.])\\s+.+");
    private static final Pattern BULLET_LIST_PREFIX_PATTERN = Pattern.compile("^\\s*[-•·●○▪◦]\\s+.+");
    private static final String DOCX_MIME = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private static final String PPTX_MIME = "application/vnd.openxmlformats-officedocument.presentationml.presentation";

    private final ObjectStorageAdapter objectStorageAdapter;
    private final ObjectMapper objectMapper;
    private final Tika tika = new Tika();

    public PoiParseEngineAdapter(ObjectStorageAdapter objectStorageAdapter, ObjectMapper objectMapper) {
        this.objectStorageAdapter = objectStorageAdapter;
        this.objectMapper = objectMapper;
    }

    @Override
    public ParseExecutionResult parse(ParseExecutionRequest request) {
        List<ParsedFragment> fragments = new ArrayList<>();
        int totalCharacters = 0;
        int succeededMaterials = 0;
        int failedMaterials = 0;
        int nextSequenceNo = 1;

        for (MaterialEntity material : request.materials()) {
            try {
                byte[] contentBytes = objectStorageAdapter.readObject(material.getStoragePath());
                MaterialParseOutcome outcome = parseMaterial(material, contentBytes, nextSequenceNo);
                fragments.addAll(outcome.fragments());
                totalCharacters += outcome.totalCharacters();
                nextSequenceNo += outcome.fragments().size();
                succeededMaterials++;
            } catch (Exception ex) {
                log.warn("POI parse failed for material {}", material.getId(), ex);
                failedMaterials++;
            }
        }

        boolean success = failedMaterials == 0 || !fragments.isEmpty();
        return new ParseExecutionResult(
                success,
                success ? null : "POI parser failed for all materials",
                fragments.size(),
                totalCharacters,
                succeededMaterials,
                failedMaterials,
                fragments.isEmpty() ? "poi-empty" : "poi-succeeded:" + fragments.size(),
                fragments
        );
    }

    @Override
    public String provider() {
        return "poi";
    }

    private MaterialParseOutcome parseMaterial(MaterialEntity material, byte[] contentBytes, int startSequenceNo) throws IOException {
        String sourceType = detectSourceType(material, contentBytes);
        if (FragmentSourceType.DOCX.name().equals(sourceType)) {
            return parseDocx(material, contentBytes, startSequenceNo);
        }
        if (FragmentSourceType.PPTX.name().equals(sourceType)) {
            return parsePptx(material, contentBytes, startSequenceNo);
        }
        return fallbackToTika(material, contentBytes, startSequenceNo, sourceType);
    }

    private MaterialParseOutcome parseDocx(MaterialEntity material, byte[] contentBytes, int startSequenceNo) throws IOException {
        List<ParsedFragment> fragments = new ArrayList<>();
        int totalCharacters = 0;
        int paragraphIndex = 0;
        int tableIndex = 0;
        int orderIndex = 0;
        int nextSequenceNo = startSequenceNo;
        Map<String, Integer> listIndexes = new LinkedHashMap<>();
        Map<String, AtomicInteger> listItemCounters = new LinkedHashMap<>();
        Integer lastAnonymousListIndex = null;
        int anonymousListSequence = 0;

        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(contentBytes))) {
            for (IBodyElement element : document.getBodyElements()) {
                orderIndex++;
                if (element instanceof XWPFParagraph paragraph) {
                    String text = cleanText(paragraph.getText());
                    if (text.isBlank()) {
                        continue;
                    }
                    paragraphIndex++;
                    Integer headingLevel = detectHeadingLevel(document, paragraph);
                    BigInteger numId = paragraph.getNumID();
                    Integer listLevel = paragraph.getNumIlvl() == null ? null : paragraph.getNumIlvl().intValue();
                    boolean isList = numId != null || listLevel != null || matchesListPrefix(text);

                    String fragmentType;
                    Map<String, Object> anchor = new LinkedHashMap<>();
                    anchor.put("orderIndex", orderIndex);
                    anchor.put("paragraphIndex", paragraphIndex);
                    if (headingLevel != null) {
                        fragmentType = FragmentType.HEADING.name();
                        anchor.put("elementType", "heading");
                        anchor.put("headingLevel", headingLevel);
                    } else if (isList) {
                        fragmentType = FragmentType.LIST.name();
                        anchor.put("elementType", "list");
                        String listKey = resolveListKey(numId, listLevel, lastAnonymousListIndex, anonymousListSequence);
                        int listIndex = listIndexes.computeIfAbsent(listKey, ignored -> listIndexes.size());
                        int itemIndex = listItemCounters.computeIfAbsent(listKey, ignored -> new AtomicInteger()).incrementAndGet();
                        if (numId == null) {
                            lastAnonymousListIndex = listIndex;
                            if (("anon:new:" + (listLevel == null ? 0 : listLevel) + ":" + anonymousListSequence).equals(listKey)) {
                                anonymousListSequence++;
                            }
                        } else {
                            lastAnonymousListIndex = null;
                        }
                        anchor.put("listIndex", listIndex);
                        anchor.put("itemIndex", itemIndex);
                        anchor.put("level", listLevel == null ? 0 : listLevel);
                    } else {
                        fragmentType = FragmentType.PARAGRAPH.name();
                        anchor.put("elementType", "paragraph");
                        lastAnonymousListIndex = null;
                    }

                    fragments.add(new ParsedFragment(
                            material.getId(),
                            FragmentSourceType.DOCX.name(),
                            fragmentType,
                            nextSequenceNo++,
                            text,
                            summarize(text),
                            toAnchorJson(anchor),
                            tokenEstimate(text)
                    ));
                    totalCharacters += text.length();
                } else if (element instanceof XWPFTable table) {
                    String text = cleanText(extractTableText(table));
                    if (text.isBlank()) {
                        tableIndex++;
                        continue;
                    }
                    Map<String, Object> anchor = new LinkedHashMap<>();
                    anchor.put("elementType", "table");
                    anchor.put("tableIndex", tableIndex);
                    anchor.put("rows", table.getRows().size());
                    anchor.put("cols", maxColumnCount(table));
                    anchor.put("orderIndex", orderIndex);

                    fragments.add(new ParsedFragment(
                            material.getId(),
                            FragmentSourceType.DOCX.name(),
                            FragmentType.TABLE.name(),
                            nextSequenceNo++,
                            text,
                            summarize(text),
                            toAnchorJson(anchor),
                            tokenEstimate(text)
                    ));
                    totalCharacters += text.length();
                    tableIndex++;
                }
            }
        } catch (Exception ex) {
            log.warn("DOCX parse failed for material {}, falling back to Tika", material.getId(), ex);
            return fallbackToTika(material, contentBytes, startSequenceNo, FragmentSourceType.DOCX.name());
        }
        return new MaterialParseOutcome(fragments, totalCharacters);
    }

    private MaterialParseOutcome fallbackToTika(MaterialEntity material, byte[] contentBytes, int startSequenceNo) throws IOException {
        return fallbackToTika(material, contentBytes, startSequenceNo, detectSourceType(material, contentBytes));
    }

    private MaterialParseOutcome fallbackToTika(MaterialEntity material, byte[] contentBytes, int startSequenceNo, String sourceType) throws IOException {
        String text;
        try {
            text = cleanText(tika.parseToString(new ByteArrayInputStream(contentBytes)));
        } catch (TikaException ex) {
            throw new IOException("Tika fallback parse failed", ex);
        }
        if (text.isBlank()) {
            return new MaterialParseOutcome(List.of(), 0);
        }
        List<ParsedFragment> fragments = new ArrayList<>();
        int totalCharacters = 0;
        int nextSequenceNo = startSequenceNo;
        int paragraphIndex = 0;
        for (String paragraph : splitParagraphs(text)) {
            paragraphIndex++;
            Map<String, Object> anchor = new LinkedHashMap<>();
            anchor.put("elementType", "paragraph");
            anchor.put("paragraphIndex", paragraphIndex);
            anchor.put("orderIndex", paragraphIndex);
            fragments.add(new ParsedFragment(
                    material.getId(),
                    sourceType,
                    FragmentType.PARAGRAPH.name(),
                    nextSequenceNo++,
                    paragraph,
                    summarize(paragraph),
                    toAnchorJson(anchor),
                    tokenEstimate(paragraph)
            ));
            totalCharacters += paragraph.length();
        }
        return new MaterialParseOutcome(fragments, totalCharacters);
    }

    private MaterialParseOutcome parsePptx(MaterialEntity material, byte[] contentBytes, int startSequenceNo) throws IOException {
        List<ParsedFragment> fragments = new ArrayList<>();
        int totalCharacters = 0;
        int nextSequenceNo = startSequenceNo;

        try (XMLSlideShow slideShow = new XMLSlideShow(new ByteArrayInputStream(contentBytes))) {
            List<XSLFSlide> slides = slideShow.getSlides();
            for (int slideIndex = 0; slideIndex < slides.size(); slideIndex++) {
                XSLFSlide slide = slides.get(slideIndex);
                try {
                    SlideParseState slideState = parseSlide(material, slideShow, slide, slideIndex + 1, nextSequenceNo);
                    fragments.addAll(slideState.fragments());
                    totalCharacters += slideState.totalCharacters();
                    nextSequenceNo = slideState.nextSequenceNo();
                } catch (Exception ex) {
                    log.warn("Failed to parse PPTX slide {} for material {}, continuing with next slide", slideIndex + 1, material.getId(), ex);
                }
            }
        } catch (Exception ex) {
            log.error("PPTX parse failed for material {}, falling back to Tika", material.getId(), ex);
            return fallbackToTika(material, contentBytes, startSequenceNo, FragmentSourceType.PPTX.name());
        }
        if (fragments.isEmpty()) {
            log.warn("PPTX parse produced no structured fragments for material {}, falling back to Tika", material.getId());
            return fallbackToTika(material, contentBytes, startSequenceNo, FragmentSourceType.PPTX.name());
        }
        return new MaterialParseOutcome(fragments, totalCharacters);
    }

    private SlideParseState parseSlide(MaterialEntity material,
                                       XMLSlideShow slideShow,
                                       XSLFSlide slide,
                                       int fallbackSlideNumber,
                                       int startSequenceNo) {
        List<ParsedFragment> fragments = new ArrayList<>();
        int totalCharacters = 0;
        int nextSequenceNo = startSequenceNo;
        int slideNumber = resolveSlideNumber(slide, fallbackSlideNumber);
        int orderIndex = 0;
        int blockIndex = 0;

        XSLFTextShape titleShape = findTitleShape(slide);
        String titleText = titleShape == null ? safeSlideTitle(slide, slideNumber, material.getId()) : safeText(titleShape, slideNumber, material.getId(), "title");
        boolean titleEmitted = false;
        if (!titleText.isBlank() && titleShape == null) {
            orderIndex++;
            fragments.add(createSlideFragment(
                    material,
                    FragmentType.HEADING.name(),
                    nextSequenceNo++,
                    titleText,
                    slideNumber,
                    null,
                    "title",
                    orderIndex
            ));
            totalCharacters += titleText.length();
            titleEmitted = true;
        }

        for (XSLFShape shape : slide.getShapes()) {
            try {
                if (shape instanceof XSLFTextShape textShape) {
                    String text = safeText(textShape, slideNumber, material.getId(), "content");
                    if (text.isBlank()) {
                        continue;
                    }
                    boolean isTitle = !titleEmitted && titleShape != null && textShape.getShapeId() == titleShape.getShapeId();
                    orderIndex++;
                    if (isTitle) {
                        fragments.add(createSlideFragment(
                                material,
                                FragmentType.HEADING.name(),
                                nextSequenceNo++,
                                text,
                                slideNumber,
                                null,
                                "title",
                                orderIndex
                        ));
                        totalCharacters += text.length();
                        titleEmitted = true;
                        continue;
                    }

                    blockIndex++;
                    fragments.add(createSlideFragment(
                            material,
                            FragmentType.SLIDE_BLOCK.name(),
                            nextSequenceNo++,
                            text,
                            slideNumber,
                            blockIndex,
                            "content",
                            orderIndex
                    ));
                    totalCharacters += text.length();
                } else if (shape instanceof XSLFTable table) {
                    String text = cleanText(extractTableText(table));
                    if (text.isBlank()) {
                        continue;
                    }
                    orderIndex++;
                    blockIndex++;
                    Map<String, Object> anchor = slideAnchor(slideNumber, "table", orderIndex);
                    anchor.put("blockIndex", blockIndex);
                    anchor.put("block", blockIndex);
                    anchor.put("rows", table.getNumberOfRows());
                    anchor.put("cols", table.getNumberOfColumns());
                    fragments.add(new ParsedFragment(
                            material.getId(),
                            FragmentSourceType.PPTX.name(),
                            FragmentType.TABLE.name(),
                            nextSequenceNo++,
                            text,
                            summarize(text),
                            toAnchorJson(anchor),
                            tokenEstimate(text)
                    ));
                    totalCharacters += text.length();
                }
            } catch (Exception ex) {
                log.warn("Failed to parse PPTX shape on slide {} for material {}, skipping shape", slideNumber, material.getId(), ex);
            }
        }

        try {
            String notesText = cleanText(extractNotesText(slideShow, slide));
            if (!notesText.isBlank()) {
                orderIndex++;
                Map<String, Object> anchor = slideAnchor(slideNumber, "notes", orderIndex);
                anchor.put("notesPreview", summarize(notesText));
                fragments.add(new ParsedFragment(
                        material.getId(),
                        FragmentSourceType.PPTX.name(),
                        FragmentType.SLIDE_NOTE.name(),
                        nextSequenceNo++,
                        notesText,
                        summarize(notesText),
                        toAnchorJson(anchor),
                        tokenEstimate(notesText)
                ));
                totalCharacters += notesText.length();
            }
        } catch (Exception ex) {
            log.warn("Failed to parse PPTX notes on slide {} for material {}, skipping notes", slideNumber, material.getId(), ex);
        }

        return new SlideParseState(fragments, totalCharacters, nextSequenceNo);
    }

    private String detectSourceType(MaterialEntity material, byte[] contentBytes) throws IOException {
        if (hasFileExtension(material, ".docx")
                || hasAnyType(material, "DOCX", "DOC")
                || hasMimeType(material, DOCX_MIME)) {
            return FragmentSourceType.DOCX.name();
        }
        if (hasFileExtension(material, ".pptx")
                || hasAnyType(material, "PPTX", "PPT")
                || hasMimeType(material, PPTX_MIME)) {
            return FragmentSourceType.PPTX.name();
        }
        String detectedMimeType = detectMimeType(contentBytes, material);
        if (DOCX_MIME.equalsIgnoreCase(detectedMimeType)) {
            return FragmentSourceType.DOCX.name();
        }
        if (PPTX_MIME.equalsIgnoreCase(detectedMimeType)) {
            return FragmentSourceType.PPTX.name();
        }
        return normalizeSourceType(material);
    }

    private Integer detectHeadingLevel(XWPFDocument document, XWPFParagraph paragraph) {
        String styleId = paragraph.getStyle();
        XWPFStyle style = styleId == null || document.getStyles() == null ? null : document.getStyles().getStyle(styleId);
        String styleName = style == null ? null : style.getName();
        Integer headingLevel = extractHeadingLevel(styleId);
        if (headingLevel != null) {
            return headingLevel;
        }
        headingLevel = extractHeadingLevel(styleName);
        if (headingLevel != null) {
            return headingLevel;
        }
        headingLevel = extractHeadingLevelFromStyleOutline(style);
        if (headingLevel != null) {
            return headingLevel;
        }
        if (paragraph.getCTP().getPPr() != null && paragraph.getCTP().getPPr().getOutlineLvl() != null) {
            return paragraph.getCTP().getPPr().getOutlineLvl().getVal().intValue() + 1;
        }
        return null;
    }

    private Integer extractHeadingLevel(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        if (normalized.isBlank()) {
            return null;
        }
        Matcher headingMatcher = HEADING_LEVEL_PATTERN.matcher(normalized);
        if (headingMatcher.find()) {
            return Integer.parseInt(headingMatcher.group(2));
        }
        String lower = normalized.toLowerCase();
        if (lower.contains("heading") || normalized.contains("标题") || lower.contains("title")) {
            Matcher digitMatcher = ANY_DIGIT_PATTERN.matcher(normalized);
            if (digitMatcher.find()) {
                return Integer.parseInt(digitMatcher.group(1));
            }
            return 1;
        }
        return null;
    }

    private Integer extractHeadingLevelFromStyleOutline(XWPFStyle style) {
        if (style == null || style.getCTStyle() == null || style.getCTStyle().getPPr() == null || style.getCTStyle().getPPr().getOutlineLvl() == null) {
            return null;
        }
        return style.getCTStyle().getPPr().getOutlineLvl().getVal().intValue() + 1;
    }

    private String resolveListKey(BigInteger numId, Integer listLevel, Integer lastAnonymousListIndex, int anonymousListSequence) {
        if (numId != null) {
            return "num:" + numId;
        }
        if (lastAnonymousListIndex != null) {
            return "anon:" + lastAnonymousListIndex;
        }
        return "anon:new:" + (listLevel == null ? 0 : listLevel) + ":" + anonymousListSequence;
    }

    private boolean matchesListPrefix(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        return ORDERED_LIST_PREFIX_PATTERN.matcher(text).matches()
                || BULLET_LIST_PREFIX_PATTERN.matcher(text).matches();
    }

    private ParsedFragment createSlideFragment(MaterialEntity material,
                                               String fragmentType,
                                               int sequenceNo,
                                               String text,
                                               int slideNumber,
                                               Integer blockIndex,
                                               String elementType,
                                               int orderIndex) {
        Map<String, Object> anchor = slideAnchor(slideNumber, elementType, orderIndex);
        if (blockIndex != null) {
            anchor.put("blockIndex", blockIndex);
            anchor.put("block", blockIndex);
        }
        if (FragmentType.HEADING.name().equals(fragmentType)) {
            anchor.put("headingLevel", 1);
        }
        return new ParsedFragment(
                material.getId(),
                FragmentSourceType.PPTX.name(),
                fragmentType,
                sequenceNo,
                text,
                summarize(text),
                toAnchorJson(anchor),
                tokenEstimate(text)
        );
    }

    private Map<String, Object> slideAnchor(int slideNumber, String elementType, int orderIndex) {
        Map<String, Object> anchor = new LinkedHashMap<>();
        anchor.put("slideNumber", slideNumber);
        anchor.put("slide", slideNumber);
        anchor.put("elementType", elementType);
        anchor.put("orderIndex", orderIndex);
        return anchor;
    }

    private XSLFTextShape findTitleShape(XSLFSlide slide) {
        String slideTitle = safeSlideTitle(slide, -1, "unknown");
        XSLFTextShape placeholderTitle = null;
        XSLFTextShape heuristicTitle = null;
        XSLFTextShape firstMeaningfulTextShape = null;
        for (XSLFShape shape : slide.getShapes()) {
            try {
                if (!(shape instanceof XSLFTextShape textShape)) {
                    continue;
                }
                String text = cleanText(textShape.getText());
                if (text.isBlank()) {
                    continue;
                }
                if (firstMeaningfulTextShape == null) {
                    firstMeaningfulTextShape = textShape;
                }
                if (!slideTitle.isBlank() && slideTitle.equals(text)) {
                    return textShape;
                }
                if (isTitlePlaceholder(textShape)) {
                    if (placeholderTitle == null) {
                        placeholderTitle = textShape;
                    }
                    continue;
                }
                if (heuristicTitle == null && isLikelyTitleShape(textShape, text)) {
                    heuristicTitle = textShape;
                }
            } catch (Exception ex) {
                log.warn("Failed to inspect PPTX text shape when detecting title, skipping shape", ex);
            }
        }
        if (placeholderTitle != null) {
            return placeholderTitle;
        }
        if (heuristicTitle != null) {
            return heuristicTitle;
        }
        if (firstMeaningfulTextShape != null) {
            String text = cleanText(firstMeaningfulTextShape.getText());
            if (looksLikeStandaloneSlideTitle(text)) {
                return firstMeaningfulTextShape;
            }
        }
        return null;
    }

    private boolean isTitlePlaceholder(XSLFTextShape textShape) {
        Placeholder placeholder = textShape.getPlaceholder();
        if (placeholder == Placeholder.TITLE || placeholder == Placeholder.CENTERED_TITLE || placeholder == Placeholder.VERTICAL_TEXT_TITLE) {
            return true;
        }
        TextShape.TextPlaceholder textPlaceholder = textShape.getTextPlaceholder();
        return textPlaceholder == TextShape.TextPlaceholder.TITLE
                || textPlaceholder == TextShape.TextPlaceholder.CENTER_TITLE;
    }

    private boolean isLikelyTitleShape(XSLFTextShape textShape, String text) {
        if (!looksLikeStandaloneSlideTitle(text)) {
            return false;
        }
        String shapeName = textShape.getShapeName();
        if (shapeName != null && shapeName.toLowerCase().contains("title")) {
            return true;
        }
        Placeholder placeholder = textShape.getPlaceholder();
        return placeholder == Placeholder.SUBTITLE;
    }

    private String extractNotesText(XMLSlideShow slideShow, XSLFSlide slide) {
        XSLFNotes notes = safeNotes(slide, slideShow);
        if (notes == null) {
            return "";
        }
        List<String> fragments = new ArrayList<>();
        for (XSLFShape shape : notes.getShapes()) {
            if (!(shape instanceof XSLFTextShape textShape)) {
                continue;
            }
            String text = cleanText(textShape.getText());
            if (!text.isBlank() && !isIgnorableNotesTextShape(textShape, text)) {
                fragments.add(text);
            }
        }
        return String.join("\n", fragments);
    }

    private boolean isIgnorableNotesTextShape(XSLFTextShape textShape, String text) {
        Placeholder placeholder = textShape.getPlaceholder();
        if (placeholder == Placeholder.DATETIME
                || placeholder == Placeholder.FOOTER
                || placeholder == Placeholder.HEADER
                || placeholder == Placeholder.SLIDE_NUMBER
                || placeholder == Placeholder.SLIDE_IMAGE) {
            return true;
        }
        String lower = text.toLowerCase();
        return lower.contains("click to edit master text styles")
                || lower.contains("second level")
                || lower.contains("third level")
                || lower.contains("fourth level")
                || lower.contains("fifth level");
    }

    private int resolveSlideNumber(XSLFSlide slide, int fallbackSlideNumber) {
        try {
            return slide.getSlideNumber() > 0 ? slide.getSlideNumber() : fallbackSlideNumber;
        } catch (Exception ex) {
            log.warn("Failed to read PPTX slide number, using fallback {}", fallbackSlideNumber, ex);
            return fallbackSlideNumber;
        }
    }

    private String safeSlideTitle(XSLFSlide slide, int slideNumber, String materialId) {
        try {
            return cleanText(slide.getTitle());
        } catch (Exception ex) {
            log.warn("Failed to read PPTX slide title on slide {} for material {}", slideNumber, materialId, ex);
            return "";
        }
    }

    private String safeText(XSLFTextShape textShape, int slideNumber, String materialId, String elementType) {
        try {
            return cleanText(textShape.getText());
        } catch (Exception ex) {
            log.warn("Failed to read PPTX {} text on slide {} for material {}", elementType, slideNumber, materialId, ex);
            return "";
        }
    }

    private XSLFNotes safeNotes(XSLFSlide slide, XMLSlideShow slideShow) {
        try {
            XSLFNotes notes = slide.getNotes();
            if (notes != null) {
                return notes;
            }
        } catch (Exception ex) {
            log.warn("Failed to inspect PPTX notes relation, skipping notes", ex);
            return null;
        }
        return null;
    }

    private boolean looksLikeStandaloneSlideTitle(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        if (text.indexOf('\n') >= 0 || text.length() > 120) {
            return false;
        }
        char last = text.charAt(text.length() - 1);
        return last != '.' && last != '。' && last != '!' && last != '！' && last != '?' && last != '？' && last != ';' && last != '；';
    }

    private boolean hasFileExtension(MaterialEntity material, String extension) {
        return hasExtension(material.getOriginalFileName(), extension) || hasExtension(material.getFileName(), extension);
    }

    private boolean hasExtension(String fileName, String extension) {
        return fileName != null && fileName.toLowerCase().endsWith(extension);
    }

    private boolean hasAnyType(MaterialEntity material, String... expectedTypes) {
        return matchesAnyIgnoreCase(material.getMaterialType(), expectedTypes)
                || matchesAnyIgnoreCase(material.getFileType(), expectedTypes);
    }

    private boolean matchesAnyIgnoreCase(String value, String... candidates) {
        if (value == null || value.isBlank()) {
            return false;
        }
        for (String candidate : candidates) {
            if (candidate.equalsIgnoreCase(value)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasMimeType(MaterialEntity material, String mimeType) {
        return mimeType.equalsIgnoreCase(material.getMimeType());
    }

    private String detectMimeType(byte[] contentBytes, MaterialEntity material) {
        try {
            String fileName = material.getOriginalFileName();
            if (fileName == null || fileName.isBlank()) {
                fileName = material.getFileName();
            }
            return tika.detect(contentBytes, fileName);
        } catch (Exception ex) {
            log.warn("Failed to detect mime type for material {}", material.getId(), ex);
            return "";
        }
    }

    private List<String> splitParagraphs(String text) {
        return java.util.Arrays.stream(text.split("\\R\\s*\\R"))
                .map(this::cleanText)
                .filter(part -> !part.isBlank())
                .toList();
    }

    private String extractTableText(XWPFTable table) {
        return table.getRows().stream()
                .map(row -> row.getTableCells().stream()
                        .map(cell -> cleanText(cell.getText()))
                        .filter(cellText -> !cellText.isBlank())
                        .reduce((left, right) -> left + " | " + right)
                        .orElse(""))
                .filter(rowText -> !rowText.isBlank())
                .reduce((left, right) -> left + "\n" + right)
                .orElse("");
    }

    private String extractTableText(XSLFTable table) {
        return table.getRows().stream()
                .map(this::extractTableRowText)
                .filter(rowText -> !rowText.isBlank())
                .reduce((left, right) -> left + "\n" + right)
                .orElse("");
    }

    private String extractTableRowText(XSLFTableRow row) {
        return row.getCells().stream()
                .map(this::extractTableCellText)
                .filter(cellText -> !cellText.isBlank())
                .reduce((left, right) -> left + " | " + right)
                .orElse("");
    }

    private String extractTableCellText(XSLFTableCell cell) {
        return cell.getTextParagraphs().stream()
                .map(paragraph -> paragraph.getTextRuns().stream()
                        .map(run -> cleanText(run.getRawText()))
                        .filter(text -> !text.isBlank())
                        .reduce("", (left, right) -> left.isBlank() ? right : left + right))
                .map(this::cleanText)
                .filter(text -> !text.isBlank())
                .reduce((left, right) -> left + "\n" + right)
                .orElse("");
    }

    private int maxColumnCount(XWPFTable table) {
        return table.getRows().stream()
                .mapToInt(row -> row.getTableCells().size())
                .max()
                .orElse(0);
    }

    private String cleanText(String value) {
        if (value == null) {
            return "";
        }
        return value.replace('\u0007', ' ').replace('\t', ' ').trim();
    }

    private String summarize(String text) {
        return text.length() <= 120 ? text : text.substring(0, 120);
    }

    private int tokenEstimate(String text) {
        return Math.max(1, text.length() / 2);
    }

    private String normalizeSourceType(MaterialEntity material) {
        String materialType = material.getMaterialType();
        if ("DOCX".equalsIgnoreCase(materialType) || "DOC".equalsIgnoreCase(materialType)) {
            return FragmentSourceType.DOCX.name();
        }
        if ("PPTX".equalsIgnoreCase(materialType) || "PPT".equalsIgnoreCase(materialType)) {
            return FragmentSourceType.PPTX.name();
        }
        return FragmentSourceType.PDF.name();
    }

    private String toAnchorJson(Map<String, Object> anchor) {
        try {
            return objectMapper.writeValueAsString(anchor);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize anchor json", ex);
        }
    }

    private record MaterialParseOutcome(List<ParsedFragment> fragments, int totalCharacters) {
    }

    private record SlideParseState(List<ParsedFragment> fragments, int totalCharacters, int nextSequenceNo) {
    }
}
