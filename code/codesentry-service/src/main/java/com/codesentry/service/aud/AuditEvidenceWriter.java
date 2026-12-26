package com.codesentry.service.aud;

import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.dao.entity.AudResultEvent;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 证据包 Excel 生成器：把导出范围内的事件写成 events.xlsx（事件清单 + 双哈希列），
 * 表头加粗带底色、冻结首行、列宽按内容设定，供审计留档与离线核对。
 */
@Component
public class AuditEvidenceWriter {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String FONT_NAME = "微软雅黑";
    private static final String[] HEADERS = {"序号", "发生时间", "项目 ID", "执行 ID", "问题 ID", "动作",
            "操作人", "来源", "理由", "前序哈希", "当前哈希"};

    /** 输出 events.xlsx 字节内容。 */
    public byte[] write(List<AudResultEvent> events) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("审计事件");
            CellStyle headerStyle = style(workbook, 10, true);
            CellStyle bodyStyle = style(workbook, 9, false);
            Row head = sheet.createRow(0);
            for (int i = 0; i < HEADERS.length; i++) {
                Cell cell = head.createCell(i);
                cell.setCellValue(HEADERS[i]);
                cell.setCellStyle(headerStyle);
            }
            int index = 1;
            for (AudResultEvent event : events) {
                Row row = sheet.createRow(index++);
                String[] values = {text(event.getSeqNo()), time(event), text(event.getProjectId()),
                        text(event.getRunId()), text(event.getIssueId()), text(event.getAction()),
                        text(event.getActorName()), text(event.getSource()), text(event.getReason()),
                        text(event.getHashPrev()), text(event.getHashCur())};
                for (int i = 0; i < values.length; i++) {
                    Cell cell = row.createCell(i);
                    cell.setCellValue(values[i]);
                    cell.setCellStyle(bodyStyle);
                }
            }
            for (int i = 0; i < HEADERS.length; i++) {
                sheet.setColumnWidth(i, i >= 9 ? 70 * 256 : (i == 8 ? 40 * 256 : 18 * 256));
            }
            sheet.createFreezePane(0, 1);
            workbook.write(buffer);
            return buffer.toByteArray();
        } catch (Exception e) {
            throw new BizException(ErrorCodes.SYS_INTERNAL, "证据包事件表生成失败：" + e.getMessage(), e);
        }
    }

    private CellStyle style(Workbook workbook, int size, boolean header) {
        Font font = workbook.createFont();
        font.setFontName(FONT_NAME);
        font.setFontHeightInPoints((short) size);
        font.setBold(header);
        CellStyle style = workbook.createCellStyle();
        style.setFont(font);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        if (header) {
            style.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            style.setAlignment(HorizontalAlignment.CENTER);
        }
        return style;
    }

    private static String time(AudResultEvent event) {
        return event.getOccurredAt() == null ? "" : TIME_FMT.format(event.getOccurredAt());
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
