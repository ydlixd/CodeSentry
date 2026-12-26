package com.codesentry.report;

import com.codesentry.common.enums.Enums;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.report.ReportModel;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Excel 渲染器：版式对齐《代码走查报告》模板。
 *
 * <p>工作表顺序：报告概览 → 代码度量统计 → 问题清单（后端）→ 问题清单（前端）→
 * 安全问题专项 → 规范符合性评估 → Git提交分析 → 整改建议与计划 → 附录。
 * 每张表首行为标题（合并单元格），次行为表头（浅底加粗、冻结），
 * 数据行自动列宽、自动换行、细边框。</p>
 */
@Component
public class ExcelReportRenderer implements ReportRenderer {

    private static final String[] SHEET_ORDER = {
            "报告概览", "代码度量统计", "问题清单（后端）", "问题清单（前端）",
            "安全问题专项", "规范符合性评估", "Git提交分析", "整改建议与计划", "附录"
    };

    @Override
    public Enums.ReportFormat format() {
        return Enums.ReportFormat.EXCEL;
    }

    @Override
    public byte[] render(ReportModel model) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
            Styles styles = new Styles(workbook);

            // 按章节的 sheet 归属分组
            Map<String, List<ReportModel.Section>> grouped = new LinkedHashMap<>();
            for (String sheet : SHEET_ORDER) {
                grouped.put(sheet, new ArrayList<>());
            }
            for (ReportModel.Section section : model.getSections()) {
                String sheet = section.getSheet() == null || section.getSheet().isBlank()
                        ? "报告概览" : section.getSheet();
                grouped.computeIfAbsent(sheet, k -> new ArrayList<>()).add(section);
            }

            writeOverview(workbook, styles, model, grouped.getOrDefault("报告概览", List.of()));
            for (String sheet : SHEET_ORDER) {
                if ("报告概览".equals(sheet)) {
                    continue;
                }
                List<ReportModel.Section> sections = grouped.get(sheet);
                if (sections != null && !sections.isEmpty()) {
                    writeSectionSheet(workbook, styles, sheet, sections);
                }
            }
            workbook.write(buffer);
            return buffer.toByteArray();
        } catch (Exception e) {
            throw new BizException(ErrorCodes.RPT_GENERATE_FAILED, "Excel 报表渲染失败：" + e.getMessage(), e);
        }
    }

    /** 报告概览：标题 + 文档信息 + 修订记录 + 审查基本信息 + 汇总。 */
    private void writeOverview(XSSFWorkbook workbook, Styles styles, ReportModel model,
                                List<ReportModel.Section> sections) {
        Sheet sheet = workbook.createSheet("报告概览");
        sheet.setColumnWidth(0, 22 * 256);
        sheet.setColumnWidth(1, 90 * 256);
        int rowIndex = 0;

        rowIndex = title(sheet, styles, rowIndex, model.getTitle(), 2);
        rowIndex = subtitle(sheet, styles, rowIndex, model.getSubtitle(), 2);
        rowIndex++;

        for (ReportModel.KeyValue kv : model.getDocInfo()) {
            Row row = sheet.createRow(rowIndex++);
            cell(row, 0, kv.label(), styles.label);
            cell(row, 1, kv.value(), styles.text);
        }
        rowIndex++;

        Row totalRow = sheet.createRow(rowIndex++);
        cell(totalRow, 0, "问题总数", styles.label);
        cell(totalRow, 1, String.valueOf(model.getSummary().getTotal()), styles.text);
        Row distRow = sheet.createRow(rowIndex++);
        cell(distRow, 0, "等级分布", styles.label);
        cell(distRow, 1, "严重 " + model.getSummary().getCritical()
                + " / 高危 " + model.getSummary().getHigh()
                + " / 中危 " + model.getSummary().getMedium()
                + " / 低危 " + model.getSummary().getLow()
                + " / 提示 " + model.getSummary().getInfo(), styles.text);
        rowIndex++;

        // 修订记录
        List<List<String>> revisions = model.getRevisions();
        if (!revisions.isEmpty()) {
            rowIndex = table(sheet, styles, rowIndex, "修订记录", revisions.get(0), revisions.subList(1, revisions.size()));
            rowIndex++;
        }
        // 审查基本信息
        if (!model.getBasicInfo().isEmpty()) {
            Row head = sheet.createRow(rowIndex++);
            cell(head, 0, "审查基本信息", styles.label);
            cell(head, 1, "", styles.text);
            for (ReportModel.KeyValue kv : model.getBasicInfo()) {
                Row row = sheet.createRow(rowIndex++);
                cell(row, 0, kv.label(), styles.label);
                cell(row, 1, kv.value(), styles.text);
            }
            rowIndex++;
        }
        // 兜底：未被归类的章节
        for (ReportModel.Section section : sections) {
            rowIndex = writeSection(sheet, styles, rowIndex, section) + 1;
        }
    }

    /** 一张工作表承载一个章节组。 */
    private void writeSectionSheet(XSSFWorkbook workbook, Styles styles, String sheetName,
                                    List<ReportModel.Section> sections) {
        Sheet sheet = workbook.createSheet(sheetName);
        int rowIndex = 0;
        int maxColumns = 1;
        for (ReportModel.Section section : sections) {
            rowIndex = writeSection(sheet, styles, rowIndex, section);
            maxColumns = Math.max(maxColumns, section.hasTable() ? section.getHeaders().size() : 1);
            rowIndex++;
        }
        for (int c = 0; c < maxColumns; c++) {
            sheet.setColumnWidth(c, (c == 0 ? 12 : c == 1 ? 10 : 30) * 256);
        }
        sheet.createFreezePane(0, 1);
    }

    private int writeSection(Sheet sheet, Styles styles, int rowIndex, ReportModel.Section section) {
        int width = section.hasTable() ? section.getHeaders().size() : 1;
        rowIndex = sectionTitle(sheet, styles, rowIndex, section.getTitle(), width);
        for (String text : section.getParagraphs()) {
            Row row = sheet.createRow(rowIndex++);
            cell(row, 0, text, styles.text);
        }
        if (section.hasTable()) {
            List<List<String>> rows = section.getRows();
            Row header = sheet.createRow(rowIndex++);
            for (int c = 0; c < section.getHeaders().size(); c++) {
                cell(header, c, section.getHeaders().get(c), styles.header);
            }
            for (List<String> values : rows) {
                Row row = sheet.createRow(rowIndex++);
                for (int c = 0; c < section.getHeaders().size(); c++) {
                    cell(row, c, c < values.size() ? values.get(c) : "", styles.text);
                }
            }
        }
        if (section.getNote() != null && !section.getNote().isBlank()) {
            Row row = sheet.createRow(rowIndex++);
            cell(row, 0, "注：" + section.getNote(), styles.note);
        }
        return rowIndex;
    }

    private int table(Sheet sheet, Styles styles, int rowIndex, String title,
                      List<String> headers, List<List<String>> rows) {
        rowIndex = sectionTitle(sheet, styles, rowIndex, title, headers.size());
        Row header = sheet.createRow(rowIndex++);
        for (int c = 0; c < headers.size(); c++) {
            cell(header, c, headers.get(c), styles.header);
        }
        for (List<String> values : rows) {
            Row row = sheet.createRow(rowIndex++);
            for (int c = 0; c < headers.size(); c++) {
                cell(row, c, c < values.size() ? values.get(c) : "", styles.text);
            }
        }
        return rowIndex;
    }

    private int title(Sheet sheet, Styles styles, int rowIndex, String text, int span) {
        Row row = sheet.createRow(rowIndex);
        cell(row, 0, text, styles.title);
        if (span > 1) {
            sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(
                    rowIndex, rowIndex, 0, span - 1));
        }
        if (row.getHeight() < 600) {
            row.setHeight((short) 600);
        }
        return rowIndex + 1;
    }

    private int subtitle(Sheet sheet, Styles styles, int rowIndex, String text, int span) {
        Row row = sheet.createRow(rowIndex);
        cell(row, 0, text == null ? "" : text, styles.subtitle);
        if (span > 1) {
            sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(
                    rowIndex, rowIndex, 0, span - 1));
        }
        return rowIndex + 1;
    }

    private int sectionTitle(Sheet sheet, Styles styles, int rowIndex, String text, int span) {
        Row row = sheet.createRow(rowIndex);
        cell(row, 0, text, styles.section);
        if (span > 1) {
            sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(
                    rowIndex, rowIndex, 0, span - 1));
        }
        return rowIndex + 1;
    }

    private void cell(Row row, int column, String value, CellStyle style) {
        var cell = row.createCell(column);
        cell.setCellValue(value == null ? "" : value);
        cell.setCellStyle(style);
    }

    /** 预置样式集合。 */
    private record Styles(CellStyle title, CellStyle subtitle, CellStyle section,
                          CellStyle header, CellStyle label, CellStyle text, CellStyle note) {

        Styles(XSSFWorkbook workbook) {
            this(build(workbook, 18, true, HorizontalAlignment.LEFT, false),
                    build(workbook, 10, false, HorizontalAlignment.LEFT, false),
                    build(workbook, 12, true, HorizontalAlignment.LEFT, true),
                    build(workbook, 10, true, HorizontalAlignment.CENTER, true),
                    build(workbook, 10, true, HorizontalAlignment.LEFT, false),
                    build(workbook, 10, false, HorizontalAlignment.LEFT, false),
                    build(workbook, 9, false, HorizontalAlignment.LEFT, false));
        }

        private static CellStyle build(XSSFWorkbook workbook, int size, boolean bold,
                                       HorizontalAlignment align, boolean shaded) {
            CellStyle style = workbook.createCellStyle();
            Font font = workbook.createFont();
            font.setFontName("微软雅黑");
            font.setFontHeightInPoints((short) size);
            font.setBold(bold);
            style.setFont(font);
            style.setAlignment(align);
            style.setVerticalAlignment(VerticalAlignment.CENTER);
            style.setWrapText(true);
            style.setBorderTop(BorderStyle.THIN);
            style.setBorderBottom(BorderStyle.THIN);
            style.setBorderLeft(BorderStyle.THIN);
            style.setBorderRight(BorderStyle.THIN);
            if (shaded) {
                style.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
                style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            }
            return style;
        }
    }
}
