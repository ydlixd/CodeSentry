package com.codesentry.service.rpt;

import com.codesentry.common.enums.Enums;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.report.ReportModel;
import com.codesentry.common.util.IdGen;
import com.codesentry.dao.entity.RptReportFile;
import com.codesentry.report.ReportRenderer;
import com.codesentry.service.ntf.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 报表生成器：选渲染器 → 组装模型 → 渲染 → 落盘 → 写 rpt_report_file → 更新任务状态。
 * 渲染失败只把任务置为 FAILED 并记录原因，不向调用线程抛出，避免同步接口因渲染异常中断。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReportGenerator {

    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmm");

    private final List<ReportRenderer> renderers;
    private final ReportDataBuilder dataBuilder;
    private final ReportFileStore fileStore;
    private final ReportStore reportStore;
    private final NotificationService notificationService;

    /** 异步生成入口：用于超过阈值的大报表，避免占用请求线程。 */
    @Async
    public void generateAsync(ReportTask task) {
        generate(task);
    }

    /** 同步生成入口：组装模型、渲染、落盘并更新任务状态。 */
    public void generate(ReportTask task) {
        try {
            ReportModel model = dataBuilder.build(task.reportNo(), task.type(), task.query(), task.generatedBy());
            byte[] content = rendererOf(task.format()).render(model);
            String fileName = fileNameOf(task, model);
            String relativePath = fileStore.store(task.reportNo(), fileName, content);
            int rows = rowCount(model);
            RptReportFile file = new RptReportFile();
            file.setId(IdGen.nextId());
            file.setReportId(task.reportId());
            file.setProjectId(task.projectId());
            file.setFileName(fileName);
            file.setFormat(task.format().name());
            file.setStoragePath(relativePath);
            file.setFileSize((long) content.length);
            file.setChecksum(ReportFileStore.sha256(content));
            file.setRowCount(rows);
            file.setDownloadCount(0);
            file.setExpireAt(task.expireAt());
            file.setStatus("READY");
            RptReportFile saved = reportStore.attachFile(file);
            reportStore.markSuccess(task.reportId(), saved.getId(), rows);
            notificationService.push(task.requesterId(), task.projectId(), "报表生成完成",
                    "报表 " + task.reportNo() + " 已生成，可前往报表中心下载。",
                    "REPORT_READY", task.reportId(), null);
        } catch (Exception e) {
            log.error("报表生成失败 reportNo={} format={}", task.reportNo(), task.format(), e);
            reportStore.markFailed(task.reportId(), e.getMessage());
        }
    }

    /** 是否存在指定格式的渲染器。 */
    public boolean supports(Enums.ReportFormat format) {
        return format != null && renderers.stream().anyMatch(renderer -> renderer.format() == format);
    }

    private ReportRenderer rendererOf(Enums.ReportFormat format) {
        return renderers.stream().filter(renderer -> renderer.format() == format).findFirst()
                .orElseThrow(() -> new BizException(ErrorCodes.RPT_FORMAT_UNSUPPORTED, "不支持的报表格式：" + format));
    }

    /** 文件名规则：CS-{类型}-{项目}-{yyyyMMddHHmm}.{ext}。 */
    private String fileNameOf(ReportTask task, ReportModel model) {
        return "CS-" + task.type().name() + "-" + token(model.getProjectName()) + "-"
                + FILE_TIME.format(LocalDateTime.now()) + "." + extension(task.format());
    }

    private static String token(String value) {
        String token = value == null ? "" : value.replaceAll("[^\\p{L}\\p{N}._-]", "");
        if (token.isBlank()) {
            return "ALL";
        }
        return token.length() > 24 ? token.substring(0, 24) : token;
    }

    private static String extension(Enums.ReportFormat format) {
        return switch (format) {
            case PDF -> "pdf";
            case EXCEL -> "xlsx";
            case WORD -> "docx";
            // add by ydlixd 20261210 原问题：switch 未声明 default，新增输出格式时缺少兜底；现改为：补 default 返回 xlsx（与本类其它下载名映射的兜底一致），现有三种格式仍走各自分支
            default -> "xlsx";
        };
    }

    private static int rowCount(ReportModel model) {
        int count = 0;
        for (ReportModel.Section section : model.getSections() == null ? List.<ReportModel.Section>of()
                : model.getSections()) {
            if (section.getTitle() != null && section.getTitle().contains("明细") && section.getRows() != null) {
                count += section.getRows().size();
            }
        }
        return count;
    }
}
