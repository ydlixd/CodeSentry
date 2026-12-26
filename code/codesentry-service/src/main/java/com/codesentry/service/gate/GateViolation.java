package com.codesentry.service.gate;

import lombok.Data;

/**
 * 门禁阻断项：指出具体触发阻断或告警的问题及原因。
 */
@Data
public class GateViolation {

    /** 问题 ID。 */
    private Long issueId;

    /** 问题编号。 */
    private String issueNo;

    /** 规则 ID。 */
    private String ruleId;

    /** 规则名称。 */
    private String ruleName;

    /** 风险等级。 */
    private String severity;

    /** 文件相对路径。 */
    private String filePath;

    /** 起始行。 */
    private Integer lineStart;

    /** 触发原因。 */
    private String reason;
}
