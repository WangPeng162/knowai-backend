package com.knowai.knowaibackend.parser;

import com.knowai.knowaibackend.domain.document.DocumentPage;
import dev.langchain4j.data.document.BlankDocumentException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 多格式解析冒烟测试。
 *
 * 不启动 Spring 容器、不依赖 Qdrant / MySQL，纯内存验证解析层：
 *  - TikaDocumentParser 能正确处理 docx / xlsx
 *  - PdfParser 仍然逐页解析、页码正确（改造不能破坏引用溯源）
 */
class MultiFormatParserTest {

    private final TikaDocumentParser tikaParser = new TikaDocumentParser();

    private final PdfParser pdfParser = new PdfParser();

    @Test
    void docx_shouldExtractText_withSinglePage() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (XWPFDocument doc = new XWPFDocument()) {
            doc.createParagraph().createRun().setText("KnowAI 支持多格式文档解析。");
            doc.createParagraph().createRun().setText("这是第二段测试内容。");
            doc.write(out);
        }

        List<DocumentPage> pages = tikaParser.parse(new ByteArrayInputStream(out.toByteArray()));

        assertEquals(1, pages.size(), "非 PDF 格式统一输出单页");
        assertEquals(1, pages.get(0).getPageNumber(), "非 PDF 格式页码固定为 1");
        assertTrue(pages.get(0).getContent().contains("多格式文档解析"));
        assertTrue(pages.get(0).getContent().contains("第二段"));
    }

    @Test
    void xlsx_shouldExtractCellText() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            var sheet = wb.createSheet("报销制度");
            var row = sheet.createRow(0);
            row.createCell(0).setCellValue("报销额度");
            row.createCell(1).setCellValue("5000元");
            wb.write(out);
        }

        List<DocumentPage> pages = tikaParser.parse(new ByteArrayInputStream(out.toByteArray()));

        assertEquals(1, pages.size());
        assertTrue(pages.get(0).getContent().contains("报销额度"));
        assertTrue(pages.get(0).getContent().contains("5000"));
    }

    @Test
    void emptyFile_shouldThrowBlankDocumentException() {
        assertThrows(BlankDocumentException.class,
                () -> tikaParser.parse(new ByteArrayInputStream(new byte[0])));
    }

    @Test
    void pdf_shouldStillParsePageByPage() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PDDocument doc = new PDDocument()) {
            addPage(doc, "Page one content");
            addPage(doc, "Page two content");
            doc.save(out);
        }

        List<DocumentPage> pages = pdfParser.parse(new ByteArrayInputStream(out.toByteArray()));

        assertEquals(2, pages.size(), "PDF 必须保持逐页解析");
        assertEquals(1, pages.get(0).getPageNumber());
        assertEquals(2, pages.get(1).getPageNumber());
        assertTrue(pages.get(0).getContent().contains("Page one"));
        assertTrue(pages.get(1).getContent().contains("Page two"));
    }

    private void addPage(PDDocument doc, String text) throws Exception {
        PDPage page = new PDPage();
        doc.addPage(page);
        try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
            cs.beginText();
            cs.setFont(PDType1Font.HELVETICA, 14);
            cs.newLineAtOffset(72, 700);
            cs.showText(text);
            cs.endText();
        }
    }
}
