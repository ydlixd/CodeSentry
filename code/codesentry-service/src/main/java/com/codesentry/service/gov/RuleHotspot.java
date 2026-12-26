package com.codesentry.service.gov;

import lombok.Data;

/**
 * 规则热点：按命中问题数排序的规则统计。
 */
@Data
public class RuleHotspot {

    /** 规则 ID。 */
    private String ruleId;

    /** 规则名称。 */
    private String ruleName;

    /** 规则默认等级。 */
    private String severity;

    /** 命中问题数。 */
    private long count;
}
