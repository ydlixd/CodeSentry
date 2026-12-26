package com.codesentry.service.rpt;

import com.codesentry.dao.entity.RptReport;
import com.codesentry.dao.entity.RptReportFile;

import java.time.LocalDateTime;

/**
 * 报表视图：rpt_report 与 rpt_report_file 的合并展示对象，供列表、详情与导出接口返回。
 */
public record ReportView(Long id, String reportNo, Long projectId, String reportType, String format, String status,
                         Integer progress, String templateCode, String scopeJson, Long fileId, Long requestedBy,
                         LocalDateTime createdAt, LocalDateTime startedAt, LocalDateTime finishedAt,
                         LocalDateTime expireAt, String errorMsg, String fileName, Long fileSize, String checksum,
                         Integer rowCount, Integer downloadCount) {

    /** 由实体组装视图，文件为空时表示尚未生成完成。 */
    public static ReportView of(RptReport report, RptReportFile file) {
        return new ReportView(report.getId(), report.getReportNo(), report.getProjectId(), report.getReportType(),
                report.getFormat(), report.getStatus(), report.getProgress(), report.getTemplateCode(),
                report.getScopeJson(), report.getFileId(), report.getRequestedBy(), report.getCreatedAt(),
                report.getStartedAt(), report.getFinishedAt(), report.getExpireAt(), report.getErrorMsg(),
                file == null ? null : file.getFileName(), file == null ? null : file.getFileSize(),
                file == null ? null : file.getChecksum(), file == null ? null : file.getRowCount(),
                file == null ? null : file.getDownloadCount());
    }
}
