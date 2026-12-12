
package com.teachingagent.test;

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;

import java.io.FileOutputStream;
import java.io.IOException;

class TestDocxGenerator {
    public static void main(String[] args) throws IOException {
        try (XWPFDocument document = new XWPFDocument()) {
            // 标题
            XWPFParagraph title = document.createParagraph();
            title.setSpacingAfter(200);
            XWPFRun titleRun = title.createRun();
            titleRun.setText("POI 解析测试文档");
            titleRun.setBold(true);
            titleRun.setFontSize(16);

            // 第一段正文
            XWPFParagraph p1 = document.createParagraph();
            XWPFRun p1Run = p1.createRun();
            p1Run.setText("这是第一段正文内容，用于测试 POI Word 解析功能。");
            p1Run.setFontSize(12);

            // 第二段正文
            XWPFParagraph p2 = document.createParagraph();
            XWPFRun p2Run = p2.createRun();
            p2Run.setText("这是第二段正文内容，包含了更多的测试文本信息。");
            p2Run.setFontSize(12);

            // 列表
            XWPFParagraph list1 = document.createParagraph();
            XWPFRun list1Run = list1.createRun();
            list1Run.setText("列表项 1：测试列表第一项");
            list1Run.setFontSize(12);

            XWPFParagraph list2 = document.createParagraph();
            XWPFRun list2Run = list2.createRun();
            list2Run.setText("列表项 2：测试列表第二项");
            list2Run.setFontSize(12);

            XWPFParagraph list3 = document.createParagraph();
            XWPFRun list3Run = list3.createRun();
            list3Run.setText("列表项 3：测试列表第三项");
            list3Run.setFontSize(12);

            // 表格
            XWPFTable table = document.createTable(3, 2);
            // 表头行
            XWPFTableRow row0 = table.getRow(0);
            row0.getCell(0).setText("姓名");
            row0.getCell(1).setText("年龄");
            // 数据行1
            XWPFTableRow row1 = table.getRow(1);
            row1.getCell(0).setText("张三");
            row1.getCell(1).setText("25");
            // 数据行2
            XWPFTableRow row2 = table.getRow(2);
            row2.getCell(0).setText("李四");
            row2.getCell(1).setText("30");

            // 写入文件
            String outputPath = "test-poi-doc.docx";
            try (FileOutputStream out = new FileOutputStream(outputPath)) {
                document.write(out);
            }
            System.out.println("Generated: " + outputPath);
        }
    }
}
