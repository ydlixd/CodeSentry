package com.codesentry.report;

import com.codesentry.common.enums.Enums;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.report.ReportModel;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfWriter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * PDF 渲染器：版式与 Word 保持一致（封面 → 文档信息 → 修订记录 → 审查基本信息 →
 * 目录 → 章/节正文与表格），A4 纵向、页脚含页码与报告名。
 *
 * <p>中文字体优先系统 TrueType（微软雅黑 / 宋体），其次 OpenPDF 内置 CJK 字体，
 * 最后回退 Helvetica，字体缺失不影响出件。</p>
 */
@Component
@Slf4j
public class PdfReportRenderer implements ReportRenderer {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Color HEADER_BG = new Color(0xED, 0xF2, 0xFF);
    private static final Color TEXT_COLOR = new Color(0x1F, 0x29, 0x37);
    private static final Color MUTED = new Color(0x6B, 0x72, 0x80);

    private final BaseFont baseFont = resolveBaseFont();

    @Override
    public Enums.ReportFormat format() {
        return Enums.ReportFormat.PDF;
    }

    @Override
    public byte[] render(ReportModel model) {
        Document document = new Document(PageSize.A4, 56, 56, 64, 72);
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try {
            PdfWriter writer = PdfWriter.getInstance(document, buffer);
            writer.setPageEvent(new FooterEvent(model));
            document.open();
            writeCover(document, model);
            document.newPage();
            writeDocInfo(document, model);
            writeRevision(document, model);
            writeBasicInfo(document, model);
            document.newPage();
            writeToc(document, model);
            document.newPage();
            writeBody(document, model);
            document.close();
            return buffer.toByteArray();
        } catch (Exception e) {
            if (document.isOpen()) {
                document.close();
            }
            throw new BizException(ErrorCodes.RPT_GENERATE_FAILED, "PDF 报表渲染失败：" + e.getMessage(), e);
        }
    }

    /* ---------------- 封面 ---------------- */

    private void writeCover(Document document, ReportModel model) throws Exception {
        for (int i = 0; i < 6; i++) {
            document.add(new Paragraph(" ", font(12, Font.NORMAL)));
        }
        document.add(centered(model.getTitle(), font(24, Font.BOLD, TEXT_COLOR)));
        if (model.getSubtitle() != null) {
            document.add(centered(model.getSubtitle(), font(11, Font.NORMAL, MUTED)));
        }
        document.add(new Paragraph(" ", font(12, Font.NORMAL)));
        document.add(new Paragraph(" ", font(12, Font.NORMAL)));
        document.add(centered("代码走查报告", font(20, Font.BOLD, new Color(0x16, 0x5D, 0xFF))));
        for (int i = 0; i < 8; i++) {
            document.add(new Paragraph(" ", font(12, Font.NORMAL)));
        }
        document.add(centered(model.getReportNo() + "  |  " + model.getVersion(), font(10, Font.NORMAL, MUTED)));
        document.add(centered("密级：" + model.getClassification(), font(9, Font.NORMAL, MUTED)));
        document.add(new Paragraph(" ", font(12, Font.NORMAL)));
        document.add(centered("本报告仅用于内部代码质量评估，请勿外传", font(9, Font.NORMAL, MUTED)));
    }

    /* ---------------- 信息表 ---------------- */

    private void writeDocInfo(Document document, ReportModel model) throws Exception {
        document.add(heading("文档信息", 16));
        document.add(kvTable(model.getDocInfo()));
        document.add(new Paragraph(" ", font(8, Font.NORMAL)));
    }

    private void writeRevision(Document document, ReportModel model) throws Exception {
        List<List<String>> rows = model.getRevisions();
        if (rows.isEmpty()) {
            return;
        }
        document.add(heading("修订记录", 13));
        document.add(dataTable(rows.get(0), rows.subList(1, rows.size())));
        document.add(new Paragraph(" ", font(8, Font.NORMAL)));
    }

    private void writeBasicInfo(Document document, ReportModel model) throws Exception {
        if (model.getBasicInfo().isEmpty()) {
            return;
        }
        document.add(heading("审查基本信息", 13));
        document.add(kvTable(model.getBasicInfo()));
        document.add(new Paragraph(" ", font(8, Font.NORMAL)));
    }

    private void writeToc(Document document, ReportModel model) throws Exception {
        document.add(heading("目  录", 16));
        for (ReportModel.TocEntry entry : model.getToc()) {
            boolean chapter = entry.level() == 1;
            Paragraph paragraph = new Paragraph((chapter ? "" : "    ") + entry.title(),
                    font(chapter ? 11 : 10, chapter ? Font.BOLD : Font.NORMAL));
            paragraph.setSpacingAfter(4);
            document.add(paragraph);
        }
    }

    /* ---------------- 正文 ---------------- */

    private void writeBody(Document document, ReportModel model) throws Exception {
        for (ReportModel.Section section : model.getSections()) {
            if (section.getLevel() == 1) {
                if (section.isPageBreakBefore()) {
                    document.newPage();
                }
                document.add(heading(section.getTitle(), 16));
            } else {
                document.add(heading(section.getTitle(), 12));
            }
            for (String text : section.getParagraphs()) {
                Paragraph paragraph = new Paragraph(text, font(10.5f, Font.NORMAL, TEXT_COLOR));
                paragraph.setLeading(17);
                paragraph.setSpacingAfter(6);
                document.add(paragraph);
            }
            if (section.hasTable()) {
                document.add(dataTable(section.getHeaders(), section.getRows()));
            }
            if (section.getNote() != null && !section.getNote().isBlank()) {
                document.add(new Paragraph("注：" + section.getNote(), font(8.5f, Font.ITALIC, MUTED)));
            }
        }
    }

    /* ---------------- 表格 ---------------- */

    private PdfPTable kvTable(List<ReportModel.KeyValue> rows) throws Exception {
        PdfPTable table = new PdfPTable(new float[]{2.2f, 7.8f});
        table.setWidthPercentage(100);
        for (ReportModel.KeyValue kv : rows) {
            table.addCell(pdfCell(kv.label(), true, false));
            table.addCell(pdfCell(kv.value(), false, false));
        }
        return table;
    }

    private PdfPTable dataTable(List<String> headers, List<List<String>> rows) throws Exception {
        int columns = Math.max(1, headers.size());
        float[] widths = new float[columns];
        for (int i = 0; i < columns; i++) {
            widths[i] = i == 0 ? 1.0f : 1.6f;
        }
        PdfPTable table = new PdfPTable(widths);
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        for (String header : headers) {
            table.addCell(pdfCell(header, true, true));
        }
        for (List<String> row : rows) {
            for (int c = 0; c < columns; c++) {
                String value = c < row.size() ? row.get(c) : "";
                table.addCell(pdfCell(value, false, false));
            }
        }
        return table;
    }

    private PdfPCell pdfCell(String text, boolean bold, boolean header) {
        PdfPCell cell = new PdfPCell(new Phrase(text == null ? "" : text,
                font(header ? 9 : 8.5f, bold ? Font.BOLD : Font.NORMAL, TEXT_COLOR)));
        cell.setPadding(4);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        if (header) {
            cell.setBackgroundColor(HEADER_BG);
        }
        return cell;
    }

    /* ---------------- 基础元素 ---------------- */

    private Paragraph heading(String text, float size) {
        Paragraph paragraph = new Paragraph(text, font(size, Font.BOLD, TEXT_COLOR));
        paragraph.setSpacingBefore(10);
        paragraph.setSpacingAfter(6);
        return paragraph;
    }

    private Paragraph centered(String text, Font font) {
        Paragraph paragraph = new Paragraph(text, font);
        paragraph.setAlignment(Element.ALIGN_CENTER);
        return paragraph;
    }

    private Font font(float size, int style) {
        return font(size, style, TEXT_COLOR);
    }

    private Font font(float size, int style, Color color) {
        return new Font(baseFont, size, style, color);
    }

    /** 中文字体探测：系统 TrueType 优先，其次 OpenPDF 内置 CJK，最后回退默认字体。 */
    private BaseFont resolveBaseFont() {
        String[] candidates = {
                "C:/Windows/Fonts/msyh.ttc,0", "C:/Windows/Fonts/msyh.ttf",
                "C:/Windows/Fonts/simhei.ttf", "C:/Windows/Fonts/simsun.ttc,0",
                "/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc,0"
        };
        for (String candidate : candidates) {
            try {
                String path = candidate.contains(",") ? candidate.substring(0, candidate.indexOf(',')) : candidate;
                if (!Files.exists(Path.of(path))) {
                    continue;
                }
                return BaseFont.createFont(candidate, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
            } catch (Exception e) {
                // add by ydlixd 20261210 原问题：空 catch 吞异常，候选字体加载失败无任何痕迹；现改为：补 warn 日志（步骤：探测系统中文字体；影响：该候选不可用，继续尝试下一个，最终回退内置 CJK 字体），行为不变
                log.warn("PDF 报表中文字体候选 {} 加载失败，跳过该候选继续探测：{}", candidate, e.getMessage());
            }
        }
        try {
            return BaseFont.createFont("STSong-Light", "UniGB-UCS2-H", BaseFont.NOT_EMBEDDED);
        } catch (Exception e) {
            try {
                return BaseFont.createFont();
            } catch (Exception fallback) {
                throw new BizException(ErrorCodes.RPT_GENERATE_FAILED, "PDF 字体不可用：" + fallback.getMessage());
            }
        }
    }

    /** 页脚：页码 + 报告名。 */
    private final class FooterEvent extends PdfPageEventHelper {

        private final ReportModel model;

        private FooterEvent(ReportModel model) {
            this.model = model;
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            var content = writer.getDirectContent();
            var footer = new Phrase("第 " + writer.getPageNumber() + " 页    "
                    + model.getTitle() + "（" + model.getVersion() + "）",
                    font(8, Font.NORMAL, MUTED));
            com.lowagie.text.pdf.ColumnText.showTextAligned(content, Element.ALIGN_CENTER, footer,
                    (document.left() + document.right()) / 2, document.bottom() - 18, 0);
        }
    }
}
