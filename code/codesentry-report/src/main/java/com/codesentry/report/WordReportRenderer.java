package com.codesentry.report;

import com.codesentry.common.enums.Enums;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.report.ReportModel;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFFooter;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageMar;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageSz;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSectPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblWidth;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STTblWidth;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Word 渲染器：版式对齐《代码走查报告》模板。
 *
 * <p>封面（大标题 + 副标题 + 报告名 + 密级）→ 文档信息表 → 修订记录 → 审查基本信息 →
 * 目录 → 按"章 / 节"输出正文，每节可含段落与表格；表格统一 Table Grid 样式、
 * 首行浅底加粗，表头跨页重复。整篇使用「微软雅黑」，正文 10.5pt，章标题 16pt。</p>
 */
@Component
@Slf4j
public class WordReportRenderer implements ReportRenderer {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String FONT = "微软雅黑";
    private static final String HEADER_FILL = "EDF2FF";

    @Override
    public Enums.ReportFormat format() {
        return Enums.ReportFormat.WORD;
    }

    @Override
    public byte[] render(ReportModel model) {
        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
            configurePage(doc);
            writeCover(doc, model);
            writeDocInfo(doc, model);
            writeRevision(doc, model);
            writeBasicInfo(doc, model);
            writeToc(doc, model);
            writeBody(doc, model);
            writeFooter(doc, model);
            doc.write(buffer);
            return buffer.toByteArray();
        } catch (Exception e) {
            throw new BizException(ErrorCodes.RPT_GENERATE_FAILED, "Word 报表渲染失败：" + e.getMessage(), e);
        }
    }

    /** A4 纵向，四边 2cm 边距（模板实测值）。 */
    private void configurePage(XWPFDocument doc) {
        CTSectPr sectPr = doc.getDocument().getBody().isSetSectPr()
                ? doc.getDocument().getBody().getSectPr()
                : doc.getDocument().getBody().addNewSectPr();
        CTPageSz pageSz = sectPr.isSetPgSz() ? sectPr.getPgSz() : sectPr.addNewPgSz();
        pageSz.setW(BigInteger.valueOf(11906));
        pageSz.setH(BigInteger.valueOf(16838));
        CTPageMar margin = sectPr.isSetPgMar() ? sectPr.getPgMar() : sectPr.addNewPgMar();
        margin.setTop(BigInteger.valueOf(1418));
        margin.setBottom(BigInteger.valueOf(1418));
        margin.setLeft(BigInteger.valueOf(1134));
        margin.setRight(BigInteger.valueOf(1134));
    }

    /* ---------------- 封面 ---------------- */

    private void writeCover(XWPFDocument doc, ReportModel model) {
        blank(doc, 6);
        paragraph(doc, model.getTitle(), 24, true, ParagraphAlignment.CENTER, "1F2937");
        if (model.getSubtitle() != null) {
            paragraph(doc, model.getSubtitle(), 11.5, false, ParagraphAlignment.CENTER, "4E5969");
        }
        blank(doc, 2);
        paragraph(doc, "代码走查报告", 20, true, ParagraphAlignment.CENTER, "165DFF");
        blank(doc, 6);
        paragraph(doc, model.getReportNo() + " ｜ " + model.getVersion(), 10, false,
                ParagraphAlignment.CENTER, "86909C");
        paragraph(doc, "密级：" + model.getClassification(), 9, false, ParagraphAlignment.CENTER, "86909C");
        blank(doc, 3);
        paragraph(doc, "本报告仅用于内部代码质量评估，请勿外传", 9, false,
                ParagraphAlignment.CENTER, "86909C");
        pageBreak(doc);
    }

    /* ---------------- 文档信息 / 修订 / 基本信息 ---------------- */

    private void writeDocInfo(XWPFDocument doc, ReportModel model) {
        heading(doc, "文档信息", 16);
        XWPFTable table = table(doc, 2, model.getDocInfo().size());
        for (int i = 0; i < model.getDocInfo().size(); i++) {
            ReportModel.KeyValue kv = model.getDocInfo().get(i);
            cell(table, i, 0, kv.label(), true, false);
            cell(table, i, 1, kv.value(), false, false);
        }
        blank(doc, 1);
    }

    private void writeRevision(XWPFDocument doc, ReportModel model) {
        heading(doc, "修订记录", 14);
        List<List<String>> rows = model.getRevisions();
        if (rows.isEmpty()) {
            return;
        }
        XWPFTable table = table(doc, rows.get(0).size(), rows.size());
        for (int r = 0; r < rows.size(); r++) {
            for (int c = 0; c < rows.get(r).size(); c++) {
                cell(table, r, c, rows.get(r).get(c), r == 0, r == 0);
            }
        }
        blank(doc, 1);
    }

    private void writeBasicInfo(XWPFDocument doc, ReportModel model) {
        heading(doc, "审查基本信息", 14);
        XWPFTable table = table(doc, 2, model.getBasicInfo().size());
        for (int i = 0; i < model.getBasicInfo().size(); i++) {
            ReportModel.KeyValue kv = model.getBasicInfo().get(i);
            cell(table, i, 0, kv.label(), true, false);
            cell(table, i, 1, kv.value(), false, false);
        }
        blank(doc, 1);
    }

    /* ---------------- 目录 ---------------- */

    private void writeToc(XWPFDocument doc, ReportModel model) {
        pageBreak(doc);
        heading(doc, "目  录", 16);
        for (ReportModel.TocEntry entry : model.getToc()) {
            boolean chapter = entry.level() == 1;
            XWPFParagraph paragraph = doc.createParagraph();
            paragraph.setSpacingAfter(60);
            XWPFRun run = paragraph.createRun();
            run.setFontFamily(FONT);
            run.setFontSize(chapter ? 11 : 10);
            run.setBold(chapter);
            run.setText((chapter ? "" : "      ") + entry.title());
        }
        pageBreak(doc);
    }

    /* ---------------- 正文 ---------------- */

    private void writeBody(XWPFDocument doc, ReportModel model) {
        for (ReportModel.Section section : model.getSections()) {
            if (section.getLevel() == 1) {
                if (section.isPageBreakBefore()) {
                    pageBreak(doc);
                }
                heading(doc, section.getTitle(), 16);
            } else {
                heading(doc, section.getTitle(), 12.5);
            }
            for (String text : section.getParagraphs()) {
                paragraph(doc, text, 10.5, false, ParagraphAlignment.LEFT, "1F2937");
            }
            if (section.hasTable()) {
                writeTable(doc, section);
            }
            if (section.getNote() != null && !section.getNote().isBlank()) {
                paragraph(doc, "注：" + section.getNote(), 9, false, ParagraphAlignment.LEFT, "86909C");
            }
        }
    }

    private void writeTable(XWPFDocument doc, ReportModel.Section section) {
        List<String> headers = section.getHeaders();
        List<List<String>> rows = section.getRows();
        boolean withIndex = !rows.isEmpty() && rows.get(0).size() == headers.size() + 1;
        int columns = headers.size() + (withIndex ? 1 : 0);
        XWPFTable table = table(doc, columns, rows.size() + 1);
        int offset = 0;
        if (withIndex) {
            cell(table, 0, 0, "序号", true, true);
            offset = 1;
        }
        for (int c = 0; c < headers.size(); c++) {
            cell(table, 0, c + offset, headers.get(c), true, true);
        }
        repeatHeader(table.getRow(0));
        for (int r = 0; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            int rowOffset = 0;
            if (withIndex) {
                cell(table, r + 1, 0, String.valueOf(r + 1), false, false);
                rowOffset = 1;
            }
            for (int c = 0; c < headers.size(); c++) {
                String value = c < row.size() ? row.get(c) : "";
                cell(table, r + 1, c + rowOffset, value, false, false);
            }
        }
        blank(doc, 1);
    }

    /* ---------------- 页脚 ---------------- */

    private void writeFooter(XWPFDocument doc, ReportModel model) {
        try {
            org.apache.poi.xwpf.model.XWPFHeaderFooterPolicy policy = doc.createHeaderFooterPolicy();
            XWPFFooter footer = policy.createFooter(org.apache.poi.xwpf.model.XWPFHeaderFooterPolicy.DEFAULT);
            XWPFParagraph paragraph = footer.createParagraph();
            paragraph.setAlignment(ParagraphAlignment.CENTER);
            XWPFRun run = paragraph.createRun();
            run.setFontFamily(FONT);
            run.setFontSize(9);
            run.setText("第 ");
            appendField(run, "PAGE");
            run.setText(" 页    " + model.getTitle() + "（" + model.getVersion() + "）");
        } catch (Exception e) {
            // add by ydlixd 20261210 原问题：空 catch 吞异常，页脚写入失败无任何痕迹；现改为：补 warn 日志（步骤：创建页脚与页码域；影响：报告仍可正常生成，仅缺页码页脚），不改变出件行为
            log.warn("Word 报表页脚写入失败，本次出件将缺少页码页脚，正文不受影响：{}", e.getMessage());
        }
    }

    /* ---------------- 基础排版 ---------------- */

    private void heading(XWPFDocument doc, String text, double size) {
        XWPFParagraph paragraph = doc.createParagraph();
        paragraph.setSpacingBefore(180);
        paragraph.setSpacingAfter(120);
        XWPFRun run = paragraph.createRun();
        run.setFontFamily(FONT);
        run.setText(text);
        run.setBold(true);
        run.setFontSize(size);
        run.setColor("1F2937");
    }

    private void paragraph(XWPFDocument doc, String text, double size, boolean bold,
                           ParagraphAlignment align, String color) {
        XWPFParagraph paragraph = doc.createParagraph();
        paragraph.setAlignment(align);
        paragraph.setSpacingAfter(80);
        paragraph.setSpacingBetween(1.4);
        XWPFRun run = paragraph.createRun();
        run.setFontFamily(FONT);
        run.setText(text == null ? "" : text);
        run.setBold(bold);
        run.setFontSize(size);
        run.setColor(color);
    }

    private void blank(XWPFDocument doc, int count) {
        for (int i = 0; i < count; i++) {
            doc.createParagraph();
        }
    }

    private void pageBreak(XWPFDocument doc) {
        XWPFParagraph paragraph = doc.createParagraph();
        paragraph.setPageBreak(true);
    }

    private XWPFTable table(XWPFDocument doc, int columns, int rows) {
        XWPFTable table = doc.createTable(Math.max(rows, 1), Math.max(columns, 1));
        CTTblPr tblPr = table.getCTTbl().getTblPr() == null
                ? table.getCTTbl().addNewTblPr() : table.getCTTbl().getTblPr();
        CTTblWidth width = tblPr.isSetTblW() ? tblPr.getTblW() : tblPr.addNewTblW();
        width.setType(STTblWidth.PCT);
        width.setW(BigInteger.valueOf(5000));
        table.setStyleID("Table Grid");
        // POI 有时不生成 tblGrid，缺少它 Word 会按等分列渲染、python-docx 也无法读取列
        org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTbl ctTbl = table.getCTTbl();
        org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblGrid grid =
                ctTbl.getTblGrid() == null ? ctTbl.addNewTblGrid() : ctTbl.getTblGrid();
        if (grid.sizeOfGridColArray() == 0) {
            int columnWidth = 9638 / Math.max(columns, 1);
            for (int i = 0; i < Math.max(columns, 1); i++) {
                grid.addNewGridCol().setW(BigInteger.valueOf(columnWidth));
            }
        }
        return table;
    }

    private void cell(XWPFTable table, int row, int column, String text, boolean bold, boolean header) {
        XWPFTableRow tableRow = table.getRow(row);
        if (tableRow == null) {
            return;
        }
        XWPFTableCell cell = tableRow.getCell(column);
        if (cell == null) {
            return;
        }
        cell.setVerticalAlignment(XWPFTableCell.XWPFVertAlign.CENTER);
        XWPFParagraph paragraph = cell.getParagraphs().isEmpty()
                ? cell.addParagraph() : cell.getParagraphs().get(0);
        paragraph.setSpacingAfter(0);
        XWPFRun run = paragraph.createRun();
        run.setFontFamily(FONT);
        run.setText(text == null ? "" : text);
        run.setBold(bold);
        run.setFontSize(header ? 9.5 : 9);
        run.setColor(header ? "1F2937" : "374151");
        if (header) {
            shade(cell, HEADER_FILL);
        }
    }

    private void shade(XWPFTableCell cell, String hex) {
        cell.setColor(hex);
    }

    private void repeatHeader(XWPFTableRow row) {
        if (row == null) {
            return;
        }
        row.setRepeatHeader(true);
    }

    private void appendField(XWPFRun run, String field) {
        try {
            var ctr = run.getCTR();
            var fldChar = ctr.addNewFldChar();
            fldChar.setFldCharType(org.openxmlformats.schemas.wordprocessingml.x2006.main.STFldCharType.BEGIN);
            var instr = ctr.addNewInstrText();
            instr.setStringValue(field);
            var separate = ctr.addNewFldChar();
            separate.setFldCharType(org.openxmlformats.schemas.wordprocessingml.x2006.main.STFldCharType.SEPARATE);
        } catch (RuntimeException e) {
            run.setText("1");
        }
    }
}
