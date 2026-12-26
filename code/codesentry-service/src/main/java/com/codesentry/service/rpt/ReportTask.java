package com.codesentry.service.rpt;

import com.codesentry.common.enums.Enums;

import java.time.LocalDateTime;

/**
 * 报表生成任务参数：渲染所需的最小上下文，同步与异步生成共用。
 */
public record ReportTask(Long reportId, String reportNo, Long projectId, Long requesterId, Enums.ReportType type,
                         Enums.ReportFormat format, ReportQuery query, String generatedBy,
                         LocalDateTime expireAt) {
}
