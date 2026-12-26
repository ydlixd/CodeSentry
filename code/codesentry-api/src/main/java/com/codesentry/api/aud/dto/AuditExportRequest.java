package com.codesentry.api.aud.dto;

/**
 * 审计证据包导出请求：时间范围必填且跨度不超过 90 天，projectId 为 0 或空表示跨项目导出。
 */
public record AuditExportRequest(
        Long projectId,
        Long runId,
        String rangeStart,
        String rangeEnd) {
}
