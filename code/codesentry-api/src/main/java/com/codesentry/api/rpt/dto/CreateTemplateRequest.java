package com.codesentry.api.rpt.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 报表模板登记请求：reportType/format/templateName/templateVersion/contentBase64 必填，
 * contentBase64 为模板文件内容的 Base64 编码，remark 可选。
 */
public record CreateTemplateRequest(
        @NotBlank(message = "报表类型不能为空") String reportType,
        @NotBlank(message = "输出格式不能为空") String format,
        @NotBlank(message = "模板名称不能为空") String templateName,
        @NotBlank(message = "模板版本号不能为空") String templateVersion,
        @NotBlank(message = "模板内容不能为空") String contentBase64,
        String remark) {
}
