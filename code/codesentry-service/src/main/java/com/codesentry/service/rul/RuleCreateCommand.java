package com.codesentry.service.rul;

import lombok.Data;

import java.util.Map;

/**
 * 自定义规则创建命令：以正则表达式或模式 JSON 定义，落库为 builtin=0 的自定义规则。
 */
@Data
public class RuleCreateCommand {

    /** 自定义规则 ID，可空，空则自动生成。 */
    private String ruleId;

    /** 规则名称。 */
    private String name;

    /** 语言，默认 OTHER。 */
    private String language;

    /** 检测维度。 */
    private String category;

    /** 检测维度（多选）。 */
    private java.util.List<String> categories;

    /** 风险等级。 */
    private String severity;

    /** 原始正则表达式，与 patternJson 二选一。 */
    private String pattern;

    /** 正则 flags，如 i/m/s。 */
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
