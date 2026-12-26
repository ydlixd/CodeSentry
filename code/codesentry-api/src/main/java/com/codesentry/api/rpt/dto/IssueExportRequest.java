package com.codesentry.api.rpt.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 问题清单直接导出请求：按项目/执行/等级/状态/关键字筛选后直接生成报表，格式必填。
 */
public record IssueExportRequest(
        Long projectId,
        Long runId,
        String severity,
        String status,
        String keyword,
        String rangeStart,
        String rangeEnd,
        @NotBlank(message = "输出格式不能为空") String format) {
}
