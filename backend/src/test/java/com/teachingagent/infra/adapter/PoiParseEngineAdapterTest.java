package com.teachingagent.infra.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.material.entity.MaterialEntity;
import org.apache.poi.sl.usermodel.Placeholder;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFNotes;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.apache.poi.xslf.usermodel.XSLFTextBox;
import org.apache.poi.xwpf.usermodel.XWPFAbstractNum;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFNumbering;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTAbstractNum;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTLvl;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STNumberFormat;

import java.awt.Rectangle;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PoiParseEngineAdapterTest {

    @Mock
    private ObjectStorageAdapter objectStorageAdapter;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shouldParseDocxIntoStructuredFragmentsInDocumentOrder() throws Exception {
        MaterialEntity material = new MaterialEntity();
        material.setId("mat_1");
        material.setStoragePath("mock://docx/sample.docx");
        material.setOriginalFileName("sample.docx");
        material.setMaterialType("DOCX");

        when(objectStorageAdapter.readObject(material.getStoragePath())).thenReturn(createDocxSample());

        PoiParseEngineAdapter adapter = new PoiParseEngineAdapter(objectStorageAdapter, objectMapper);
        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(
                new ParseEngineAdapter.ParseExecutionRequest("parse_1", "proj_1", "FULL", List.of(material), false)
        );

        assertThat(result.success()).isTrue();
        assertThat(result.succeededMaterials()).isEqualTo(1);
        assertThat(result.failedMaterials()).isEqualTo(0);
        assertThat(result.fragments()).hasSize(4);

        assertThat(result.fragments().get(0).fragmentType()).isEqualTo("HEADING");
        assertThat(result.fragments().get(0).sequenceNo()).isEqualTo(1);
        assertAnchor(result.fragments().get(0).anchorJson(), "heading", 1, 1, 1);

        assertThat(result.fragments().get(1).fragmentType()).isEqualTo("PARAGRAPH");
        assertThat(result.fragments().get(1).sequenceNo()).isEqualTo(2);
        assertAnchor(result.fragments().get(1).anchorJson(), "paragraph", null, 2, 2);

        assertThat(result.fragments().get(2).fragmentType()).isEqualTo("LIST");
        assertThat(result.fragments().get(2).sequenceNo()).isEqualTo(3);
        JsonNode listAnchor = objectMapper.readTree(result.fragments().get(2).anchorJson());
        assertThat(listAnchor.path("elementType").asText()).isEqualTo("list");
        assertThat(listAnchor.path("paragraphIndex").asInt()).isEqualTo(3);
        assertThat(listAnchor.path("listIndex").asInt()).isEqualTo(0);
        assertThat(listAnchor.path("itemIndex").asInt()).isEqualTo(1);
        assertThat(listAnchor.path("orderIndex").asInt()).isEqualTo(3);

        assertThat(result.fragments().get(3).fragmentType()).isEqualTo("TABLE");
        assertThat(result.fragments().get(3).sequenceNo()).isEqualTo(4);
        JsonNode tableAnchor = objectMapper.readTree(result.fragments().get(3).anchorJson());
        assertThat(tableAnchor.path("elementType").asText()).isEqualTo("table");
        assertThat(tableAnchor.path("tableIndex").asInt()).isEqualTo(0);
        assertThat(tableAnchor.path("rows").asInt()).isEqualTo(2);
        assertThat(tableAnchor.path("cols").asInt()).isEqualTo(2);
        assertThat(tableAnchor.path("orderIndex").asInt()).isEqualTo(4);
    }

    @Test
    void shouldRecognizeHeadingByOutlineLevelAndListByNumIlvl() throws Exception {
        MaterialEntity material = new MaterialEntity();
        material.setId("mat_2");
        material.setStoragePath("mock://docx/outline.docx");
        material.setOriginalFileName("outline.docx");
        material.setMaterialType("DOCX");

        when(objectStorageAdapter.readObject(material.getStoragePath())).thenReturn(createOutlineAndListLevelDocxSample());

        PoiParseEngineAdapter adapter = new PoiParseEngineAdapter(objectStorageAdapter, objectMapper);
        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(
                new ParseEngineAdapter.ParseExecutionRequest("parse_2", "proj_1", "FULL", List.of(material), false)
        );

        assertThat(result.fragments()).hasSize(2);
        assertThat(result.fragments().get(0).fragmentType()).isEqualTo("HEADING");
        assertThat(objectMapper.readTree(result.fragments().get(0).anchorJson()).path("headingLevel").asInt()).isEqualTo(2);

        JsonNode listAnchor = objectMapper.readTree(result.fragments().get(1).anchorJson());
        assertThat(result.fragments().get(1).fragmentType()).isEqualTo("LIST");
        assertThat(listAnchor.path("level").asInt()).isEqualTo(1);
        assertThat(listAnchor.path("itemIndex").asInt()).isEqualTo(1);
    }

    @Test
    void shouldRecognizeHeadingAndListFromCommonDocxStyleNamesAndPrefixes() throws Exception {
        MaterialEntity material = new MaterialEntity();
        material.setId("mat_3");
        material.setStoragePath("mock://docx/realistic.docx");
        material.setOriginalFileName("realistic.docx");
        material.setMaterialType("DOCX");

        when(objectStorageAdapter.readObject(material.getStoragePath())).thenReturn(createRealisticStyleDocxSample());

        PoiParseEngineAdapter adapter = new PoiParseEngineAdapter(objectStorageAdapter, objectMapper);
        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(
                new ParseEngineAdapter.ParseExecutionRequest("parse_3", "proj_1", "FULL", List.of(material), false)
        );

        assertThat(result.fragments()).hasSize(4);

        JsonNode headingAnchor = objectMapper.readTree(result.fragments().get(0).anchorJson());
        assertThat(result.fragments().get(0).fragmentType()).isEqualTo("HEADING");
        assertThat(headingAnchor.path("headingLevel").asInt()).isEqualTo(1);
        assertThat(headingAnchor.path("paragraphIndex").asInt()).isEqualTo(1);
        assertThat(headingAnchor.path("orderIndex").asInt()).isEqualTo(1);

        assertThat(result.fragments().get(1).fragmentType()).isEqualTo("PARAGRAPH");

        JsonNode orderedListAnchor = objectMapper.readTree(result.fragments().get(2).anchorJson());
        assertThat(result.fragments().get(2).fragmentType()).isEqualTo("LIST");
        assertThat(orderedListAnchor.path("listIndex").asInt()).isEqualTo(0);
        assertThat(orderedListAnchor.path("itemIndex").asInt()).isEqualTo(1);
        assertThat(orderedListAnchor.path("level").asInt()).isEqualTo(0);

        JsonNode bulletListAnchor = objectMapper.readTree(result.fragments().get(3).anchorJson());
        assertThat(result.fragments().get(3).fragmentType()).isEqualTo("LIST");
        assertThat(bulletListAnchor.path("listIndex").asInt()).isEqualTo(1);
        assertThat(bulletListAnchor.path("itemIndex").asInt()).isEqualTo(1);
        assertThat(bulletListAnchor.path("level").asInt()).isEqualTo(0);
    }

    @Test
    void shouldParsePptxIntoSlideStructuredFragmentsIncludingNotes() throws Exception {
        MaterialEntity material = new MaterialEntity();
        material.setId("ppt_1");
        material.setStoragePath("mock://pptx/sample.pptx");
        material.setOriginalFileName("sample.pptx");
        material.setMaterialType("PPTX");

        when(objectStorageAdapter.readObject(material.getStoragePath())).thenReturn(createPptxSample());

        PoiParseEngineAdapter adapter = new PoiParseEngineAdapter(objectStorageAdapter, objectMapper);
        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(
                new ParseEngineAdapter.ParseExecutionRequest("parse_ppt_1", "proj_1", "FULL", List.of(material), false)
        );

        assertThat(result.success()).isTrue();
        assertThat(result.fragments()).hasSize(4);

        JsonNode headingAnchor = objectMapper.readTree(result.fragments().get(0).anchorJson());
        assertThat(result.fragments().get(0).sourceType()).isEqualTo("PPTX");
        assertThat(result.fragments().get(0).fragmentType()).isEqualTo("HEADING");
        assertThat(result.fragments().get(0).sequenceNo()).isEqualTo(1);
        assertThat(headingAnchor.path("slideNumber").asInt()).isEqualTo(1);
        assertThat(headingAnchor.path("elementType").asText()).isEqualTo("title");
        assertThat(headingAnchor.path("orderIndex").asInt()).isEqualTo(1);

        JsonNode blockAnchor = objectMapper.readTree(result.fragments().get(1).anchorJson());
        assertThat(result.fragments().get(1).fragmentType()).isEqualTo("SLIDE_BLOCK");
        assertThat(result.fragments().get(1).sequenceNo()).isEqualTo(2);
        assertThat(blockAnchor.path("slideNumber").asInt()).isEqualTo(1);
        assertThat(blockAnchor.path("blockIndex").asInt()).isEqualTo(1);
        assertThat(blockAnchor.path("orderIndex").asInt()).isEqualTo(2);
        assertThat(blockAnchor.path("elementType").asText()).isEqualTo("content");

        JsonNode tableAnchor = objectMapper.readTree(result.fragments().get(2).anchorJson());
        assertThat(result.fragments().get(2).fragmentType()).isEqualTo("TABLE");
        assertThat(result.fragments().get(2).sequenceNo()).isEqualTo(3);
        assertThat(tableAnchor.path("slideNumber").asInt()).isEqualTo(1);
        assertThat(tableAnchor.path("blockIndex").asInt()).isEqualTo(2);
        assertThat(tableAnchor.path("rows").asInt()).isEqualTo(2);
        assertThat(tableAnchor.path("cols").asInt()).isEqualTo(2);
        assertThat(tableAnchor.path("orderIndex").asInt()).isEqualTo(3);

        JsonNode notesAnchor = objectMapper.readTree(result.fragments().get(3).anchorJson());
        assertThat(result.fragments().get(3).fragmentType()).isEqualTo("SLIDE_NOTE");
        assertThat(result.fragments().get(3).sequenceNo()).isEqualTo(4);
        assertThat(result.fragments().get(3).contentText()).contains("讲解重点");
        assertThat(notesAnchor.path("slideNumber").asInt()).isEqualTo(1);
        assertThat(notesAnchor.path("elementType").asText()).isEqualTo("notes");
        assertThat(notesAnchor.path("orderIndex").asInt()).isEqualTo(4);
    }

    @Test
    void shouldSkipEmptyPptxNotesWithoutFailing() throws Exception {
        MaterialEntity material = new MaterialEntity();
        material.setId("ppt_2");
        material.setStoragePath("mock://pptx/no-notes.pptx");
        material.setOriginalFileName("no-notes.pptx");
        material.setMaterialType("PPTX");

        when(objectStorageAdapter.readObject(material.getStoragePath())).thenReturn(createPptxWithoutNotesSample());

        PoiParseEngineAdapter adapter = new PoiParseEngineAdapter(objectStorageAdapter, objectMapper);
        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(
                new ParseEngineAdapter.ParseExecutionRequest("parse_ppt_2", "proj_1", "FULL", List.of(material), false)
        );

        assertThat(result.success()).isTrue();
        assertThat(result.fragments()).hasSize(2);
        assertThat(result.fragments()).extracting(ParseEngineAdapter.ParsedFragment::fragmentType)
                .containsExactly("HEADING", "SLIDE_BLOCK");
    }

    @Test
    void shouldKeepNonPptxFilesOutOfPptBranch() throws Exception {
        MaterialEntity material = new MaterialEntity();
        material.setId("txt_1");
        material.setStoragePath("mock://txt/sample.txt");
        material.setOriginalFileName("sample.txt");
        material.setMaterialType("PDF");

        when(objectStorageAdapter.readObject(material.getStoragePath()))
                .thenReturn("第一段内容\n\n第二段内容".getBytes(StandardCharsets.UTF_8));

        PoiParseEngineAdapter adapter = new PoiParseEngineAdapter(objectStorageAdapter, objectMapper);
        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(
                new ParseEngineAdapter.ParseExecutionRequest("parse_txt_1", "proj_1", "FULL", List.of(material), false)
        );

        assertThat(result.success()).isTrue();
        assertThat(result.fragments()).isNotEmpty();
        JsonNode anchor = objectMapper.readTree(result.fragments().get(0).anchorJson());
        assertThat(result.fragments().get(0).sourceType()).isEqualTo("PDF");
        assertThat(result.fragments().get(0).fragmentType()).isEqualTo("PARAGRAPH");
        assertThat(anchor.has("slideNumber")).isFalse();
        assertThat(anchor.has("blockIndex")).isFalse();
        assertThat(anchor.path("elementType").asText()).isEqualTo("paragraph");
    }

    @Test
    void shouldParsePptxWhenOriginalFileNameMissing() throws Exception {
        MaterialEntity material = new MaterialEntity();
        material.setId("ppt_3");
        material.setStoragePath("mock://pptx/no-original-name");
        material.setOriginalFileName(null);
        material.setFileName("stored-object-without-extension");
        material.setMaterialType("PPTX");
        material.setFileType("PPTX");

        when(objectStorageAdapter.readObject(material.getStoragePath())).thenReturn(createPptxWithTextboxTitleSample());

        PoiParseEngineAdapter adapter = new PoiParseEngineAdapter(objectStorageAdapter, objectMapper);
        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(
                new ParseEngineAdapter.ParseExecutionRequest("parse_ppt_3", "proj_1", "FULL", List.of(material), false)
        );

        assertThat(result.success()).isTrue();
        assertThat(result.fragments()).extracting(ParseEngineAdapter.ParsedFragment::fragmentType)
                .containsExactly("HEADING", "SLIDE_BLOCK");

        JsonNode headingAnchor = objectMapper.readTree(result.fragments().get(0).anchorJson());
        assertThat(headingAnchor.path("slideNumber").asInt()).isEqualTo(1);
        assertThat(headingAnchor.path("elementType").asText()).isEqualTo("title");

        JsonNode blockAnchor = objectMapper.readTree(result.fragments().get(1).anchorJson());
        assertThat(blockAnchor.path("slideNumber").asInt()).isEqualTo(1);
        assertThat(blockAnchor.path("blockIndex").asInt()).isEqualTo(1);
        assertThat(blockAnchor.path("elementType").asText()).isEqualTo("content");
    }

    @Test
    void shouldDetectPptxFromContentWhenMetadataMissing() throws Exception {
        MaterialEntity material = new MaterialEntity();
        material.setId("ppt_4");
        material.setStoragePath("mock://pptx/no-metadata");
        material.setOriginalFileName(null);
        material.setFileName(null);
        material.setMaterialType(null);
        material.setFileType(null);
        material.setMimeType(null);

        when(objectStorageAdapter.readObject(material.getStoragePath())).thenReturn(createPptxWithTextboxTitleSample());

        PoiParseEngineAdapter adapter = new PoiParseEngineAdapter(objectStorageAdapter, objectMapper);
        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(
                new ParseEngineAdapter.ParseExecutionRequest("parse_ppt_4", "proj_1", "FULL", List.of(material), false)
        );

        assertThat(result.success()).isTrue();
        assertThat(result.fragments()).extracting(ParseEngineAdapter.ParsedFragment::sourceType)
                .containsOnly("PPTX");
        assertThat(result.fragments()).extracting(ParseEngineAdapter.ParsedFragment::fragmentType)
                .containsExactly("HEADING", "SLIDE_BLOCK");
    }

    @Test
    void shouldParseTwoTablesOnSameSlideAsSeparateTableFragments() throws Exception {
        MaterialEntity material = new MaterialEntity();
        material.setId("ppt_multi_table");
        material.setStoragePath("mock://pptx/two-tables.pptx");
        material.setOriginalFileName("two-tables.pptx");
        material.setMaterialType("PPTX");

        when(objectStorageAdapter.readObject(material.getStoragePath())).thenReturn(createPptxWithTwoTablesOnSameSlide());

        PoiParseEngineAdapter adapter = new PoiParseEngineAdapter(objectStorageAdapter, objectMapper);
        ParseEngineAdapter.ParseExecutionResult result = adapter.parse(
                new ParseEngineAdapter.ParseExecutionRequest("parse_ppt_multi_table", "proj_1", "FULL", List.of(material), false)
        );

        assertThat(result.success()).isTrue();
        // 结构：HEADING(1) + TABLE(2) + TABLE(3) = 3 fragments
        assertThat(result.fragments()).hasSize(3);

        // 验证第一个表格
        JsonNode table1Anchor = objectMapper.readTree(result.fragments().get(1).anchorJson());
        assertThat(result.fragments().get(1).fragmentType()).isEqualTo("TABLE");
        assertThat(result.fragments().get(1).contentText()).contains("表格一标题");
        assertThat(result.fragments().get(1).contentText()).contains("项目A");
        assertThat(result.fragments().get(1).contentText()).contains("100");
        assertThat(table1Anchor.path("blockIndex").asInt()).isEqualTo(1);
        assertThat(table1Anchor.path("rows").asInt()).isEqualTo(2);
        assertThat(table1Anchor.path("cols").asInt()).isEqualTo(2);

        // 验证第二个表格
        JsonNode table2Anchor = objectMapper.readTree(result.fragments().get(2).anchorJson());
        assertThat(result.fragments().get(2).fragmentType()).isEqualTo("TABLE");
        assertThat(result.fragments().get(2).contentText()).contains("表格二标题");
        assertThat(result.fragments().get(2).contentText()).contains("项目B");
        assertThat(result.fragments().get(2).contentText()).contains("200");
        assertThat(table2Anchor.path("blockIndex").asInt()).isEqualTo(2); // blockIndex 应该是 2，不是 1
        assertThat(table2Anchor.path("rows").asInt()).isEqualTo(2);
        assertThat(table2Anchor.path("cols").asInt()).isEqualTo(2);

        // 验证两个表格的 blockIndex 不同，不会覆盖
        assertThat(table1Anchor.path("blockIndex").asInt())
                .isNotEqualTo(table2Anchor.path("blockIndex").asInt());

        // 验证 sequenceNo 递增
        assertThat(result.fragments().get(0).sequenceNo()).isEqualTo(1);
        assertThat(result.fragments().get(1).sequenceNo()).isEqualTo(2);
        assertThat(result.fragments().get(2).sequenceNo()).isEqualTo(3);
    }

    private void assertAnchor(String anchorJson, String elementType, Integer headingLevel, int paragraphIndex, int orderIndex) throws Exception {
        JsonNode anchor = objectMapper.readTree(anchorJson);
        assertThat(anchor.path("elementType").asText()).isEqualTo(elementType);
        if (headingLevel != null) {
            assertThat(anchor.path("headingLevel").asInt()).isEqualTo(headingLevel);
        }
        assertThat(anchor.path("paragraphIndex").asInt()).isEqualTo(paragraphIndex);
        assertThat(anchor.path("orderIndex").asInt()).isEqualTo(orderIndex);
    }

    private byte[] createDocxSample() throws IOException {
        try (XWPFDocument document = new XWPFDocument();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            XWPFParagraph heading = document.createParagraph();
            heading.setStyle("Heading1");
            heading.createRun().setText("Heading Sample");

            XWPFParagraph paragraph = document.createParagraph();
            paragraph.createRun().setText("Paragraph sample text.");

            BigInteger numId = createNumbering(document);
            XWPFParagraph listParagraph = document.createParagraph();
            listParagraph.setNumID(numId);
            if (listParagraph.getCTP().getPPr() == null) {
                listParagraph.getCTP().addNewPPr();
            }
            if (listParagraph.getCTP().getPPr().getNumPr() == null) {
                listParagraph.getCTP().getPPr().addNewNumPr();
            }
            if (listParagraph.getCTP().getPPr().getNumPr().getIlvl() == null) {
                listParagraph.getCTP().getPPr().getNumPr().addNewIlvl().setVal(BigInteger.ZERO);
            }
            listParagraph.createRun().setText("List sample item");

            org.apache.poi.xwpf.usermodel.XWPFTable table = document.createTable(2, 2);
            table.getRow(0).getCell(0).setText("H1");
            table.getRow(0).getCell(1).setText("H2");
            table.getRow(1).getCell(0).setText("V1");
            table.getRow(1).getCell(1).setText("V2");

            document.write(outputStream);
            return outputStream.toByteArray();
        }
    }

    private BigInteger createNumbering(XWPFDocument document) {
        XWPFNumbering numbering = document.createNumbering();
        CTAbstractNum abstractNum = CTAbstractNum.Factory.newInstance();
        abstractNum.setAbstractNumId(BigInteger.ZERO);
        CTLvl level = abstractNum.addNewLvl();
        level.setIlvl(BigInteger.ZERO);
        level.addNewNumFmt().setVal(STNumberFormat.BULLET);
        level.addNewLvlText().setVal("-");
        XWPFAbstractNum xwpfAbstractNum = new XWPFAbstractNum(abstractNum);
        BigInteger abstractNumId = numbering.addAbstractNum(xwpfAbstractNum);
        return numbering.addNum(abstractNumId);
    }

    private byte[] createOutlineAndListLevelDocxSample() throws IOException {
        try (XWPFDocument document = new XWPFDocument();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            XWPFParagraph heading = document.createParagraph();
            CTPPr headingProperties = heading.getCTP().isSetPPr() ? heading.getCTP().getPPr() : heading.getCTP().addNewPPr();
            headingProperties.addNewOutlineLvl().setVal(BigInteger.ONE);
            heading.createRun().setText("Outline Heading");

            XWPFParagraph listParagraph = document.createParagraph();
            CTPPr listProperties = listParagraph.getCTP().isSetPPr() ? listParagraph.getCTP().getPPr() : listParagraph.getCTP().addNewPPr();
            listProperties.addNewNumPr().addNewIlvl().setVal(BigInteger.ONE);
            listParagraph.createRun().setText("Indented list item");

            document.write(outputStream);
            return outputStream.toByteArray();
        }
    }

    private byte[] createRealisticStyleDocxSample() throws IOException {
        try (XWPFDocument document = new XWPFDocument();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            XWPFParagraph title = document.createParagraph();
            title.setStyle("Title");
            XWPFRun titleRun = title.createRun();
            titleRun.setText("课程导读");
            titleRun.setBold(true);

            XWPFParagraph paragraph = document.createParagraph();
            paragraph.createRun().setText("这是正文内容，用于模拟真实教学文档。");

            XWPFParagraph orderedList = document.createParagraph();
            orderedList.createRun().setText("1. 第一条教学目标");

            XWPFParagraph bulletList = document.createParagraph();
            bulletList.createRun().setText("• 第二条教学目标");

            document.write(outputStream);
            return outputStream.toByteArray();
        }
    }

    private byte[] createPptxSample() throws IOException {
        try (XMLSlideShow slideShow = new XMLSlideShow();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            XSLFSlide slide = slideShow.createSlide();

            XSLFTextBox title = slide.createTextBox();
            title.setAnchor(new Rectangle(36, 24, 640, 48));
            title.setPlaceholder(Placeholder.TITLE);
            title.setText("课程总览");

            XSLFTextBox content = slide.createTextBox();
            content.setAnchor(new Rectangle(36, 96, 640, 120));
            content.setText("本页正文块用于说明教学目标和课堂安排。");

            XSLFTable table = slide.createTable(2, 2);
            table.setAnchor(new Rectangle(36, 230, 400, 120));
            table.getCell(0, 0).setText("章节");
            table.getCell(0, 1).setText("重点");
            table.getCell(1, 0).setText("第一章");
            table.getCell(1, 1).setText("基础概念");

            slideShow.createNotesMaster();
            XSLFNotes notes = slideShow.getNotesSlide(slide);
            XSLFTextBox notesBox = notes.createTextBox();
            notesBox.setAnchor(new Rectangle(36, 36, 500, 80));
            notesBox.setText("讲解重点：先讲背景，再讲定义。");

            slideShow.write(outputStream);
            return outputStream.toByteArray();
        }
    }

    private byte[] createPptxWithoutNotesSample() throws IOException {
        try (XMLSlideShow slideShow = new XMLSlideShow();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            XSLFSlide slide = slideShow.createSlide();

            XSLFTextBox title = slide.createTextBox();
            title.setAnchor(new Rectangle(36, 24, 640, 48));
            title.setPlaceholder(Placeholder.TITLE);
            title.setText("第二页标题");

            XSLFTextBox content = slide.createTextBox();
            content.setAnchor(new Rectangle(36, 96, 640, 120));
            content.setText("没有备注时也应正常解析正文。");

            slideShow.write(outputStream);
            return outputStream.toByteArray();
        }
    }

    private byte[] createPptxWithTwoTablesOnSameSlide() throws IOException {
        try (XMLSlideShow slideShow = new XMLSlideShow();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            XSLFSlide slide = slideShow.createSlide();

            XSLFTextBox title = slide.createTextBox();
            title.setAnchor(new Rectangle(36, 24, 640, 48));
            title.setPlaceholder(Placeholder.TITLE);
            title.setText("双表格测试页");

            // 第一个表格
            XSLFTable table1 = slide.createTable(2, 2);
            table1.setAnchor(new Rectangle(36, 80, 300, 100));
            table1.getCell(0, 0).setText("表格一标题");
            table1.getCell(0, 1).setText("数值");
            table1.getCell(1, 0).setText("项目A");
            table1.getCell(1, 1).setText("100");

            // 第二个表格
            XSLFTable table2 = slide.createTable(2, 2);
            table2.setAnchor(new Rectangle(36, 200, 300, 100));
            table2.getCell(0, 0).setText("表格二标题");
            table2.getCell(0, 1).setText("数值");
            table2.getCell(1, 0).setText("项目B");
            table2.getCell(1, 1).setText("200");

            slideShow.write(outputStream);
            return outputStream.toByteArray();
        }
    }

    private byte[] createPptxWithTextboxTitleSample() throws IOException {
        try (XMLSlideShow slideShow = new XMLSlideShow();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            XSLFSlide slide = slideShow.createSlide();

            XSLFTextBox title = slide.createTextBox();
            title.setAnchor(new Rectangle(36, 24, 640, 48));
            title.setText("没有占位符的标题");

            XSLFTextBox content = slide.createTextBox();
            content.setAnchor(new Rectangle(36, 96, 640, 120));
            content.setText("正文内容块应该继续识别为 slide block。");

            slideShow.write(outputStream);
            return outputStream.toByteArray();
        }
    }
}
