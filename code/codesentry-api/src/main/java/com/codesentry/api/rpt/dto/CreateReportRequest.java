package com.codesentry.api.rpt.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 创建报表请求：reportType 与 format 必填，projectId/runId 可空表示跨项目或全量，
 * rangeStart/rangeEnd 支持 "yyyy-MM-dd HH:mm:ss" 与 ISO-8601 两种写法。
 */
public record CreateReportRequest(
        @NotBlank(message = "报表类型不能为空") String reportType,
        @NotBlank(message = "输出格式不能为空") String format,
        Long projectId,
        Long runId,
        String rangeStart,
        String rangeEnd) {
}
