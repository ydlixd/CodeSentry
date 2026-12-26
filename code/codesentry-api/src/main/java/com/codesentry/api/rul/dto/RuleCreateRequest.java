package com.codesentry.api.rul.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.Map;

/**
 * 自定义正则规则创建请求。
 */
@Data
public class RuleCreateRequest {

    /** 自定义规则 ID，可空。 */
    @Size(max = 48, message = "规则 ID 不能超过 48 个字符")
    private String ruleId;

    /** 规则名称。 */
    @NotBlank(message = "规则名称不能为空")
    @Size(max = 128, message = "规则名称不能超过 128 个字符")
    private String name;

    /** 语言。 */
    private String language;

    /** 检测维度（单值，兼容旧调用）。 */
    private String category;

    /** 检测维度（多选）；非空时优先于 category，落库为逗号分隔。 */
    private java.util.List<String> categories;

    /** 风险等级。 */
    private String severity;

    /** 原始正则表达式，与 patternJson 二选一。 */
    private String pattern;

    /** 正则 flags。 */
    private String flags;

    /** 检测模式 JSON，与 pattern 二选一。 */
    private String patternJson;

    /** 命中说明。 */
    private String message;

    /** 规则说明。 */
    private String description;

    /** 修复建议。 */
    private String remediation;

    /** CWE 编号。 */
    private String cweId;

    /** 参数默认值。 */
    private Map<String, String> params;

    /** 变更理由。 */
    private String reason;
}
