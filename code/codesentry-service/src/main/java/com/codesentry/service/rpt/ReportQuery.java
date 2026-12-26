package com.codesentry.service.rpt;

import java.time.LocalDateTime;

/**
 * 报表取数条件：项目、执行记录、首次发现时间范围、等级、状态、关键字。
 * 条件为空表示该维度不限制，由 {@link ReportDataBuilder} 统一翻译为查询条件。
 */
public record ReportQuery(Long projectId, Long runId, LocalDateTime rangeStart, LocalDateTime rangeEnd,
                          String severity, String status, String keyword) {
}
