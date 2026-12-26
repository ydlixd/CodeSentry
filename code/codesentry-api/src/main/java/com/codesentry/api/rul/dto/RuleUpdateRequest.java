package com.codesentry.api.rul.dto;

import lombok.Data;

import java.util.Map;

/**
 * 规则更新请求：启停、等级、检测模式与参数覆盖。
 */
@Data
public class RuleUpdateRequest {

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

    /** 检测模式 JSON。 */
    private String patternJson;

    /** 启停状态：1 启用 0 停用。 */
    private Integer status;

    /** 规则级参数覆盖。 */
    private Map<String, String> params;

    /** 变更理由。 */
    private String reason;
}
