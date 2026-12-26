package com.codesentry.service.rul;

import lombok.Data;

import java.util.Map;

/**
 * 规则更新命令：支持启停、等级调整、检测模式与参数覆盖更新。
 */
@Data
public class RuleUpdateCommand {

    /** 规则名称。 */
    private String name;

    /** 风险等级。 */
    private String severity;

    /** 检测维度。 */
    private String category;

    /** 规则说明。 */
    private String description;

    /** 修复建议。 */
    private String remediation;

    /** 检测模式 JSON（regex/keyword/metric）。 */
    private String patternJson;

    /** 启停状态：1 启用 0 停用。 */
    private Integer status;

    /** 规则级参数覆盖，null 表示不修改。 */
    private Map<String, String> params;

    /** 变更理由。 */
    private String reason;
}
