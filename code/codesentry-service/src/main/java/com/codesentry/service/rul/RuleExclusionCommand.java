package com.codesentry.service.rul;

import lombok.Data;

/**
 * 规则级黑白名单创建命令：按路径、目录、文件或规则维度设置排除/保护。
 */
@Data
public class RuleExclusionCommand {

    /** 项目 ID。 */
    private Long projectId;

    /** 仓库 ID，空表示项目级。 */
    private Long repoId;

    /** WHITE 排除 / BLACK 保护。 */
    private String exclusionType;

    /** PATH / DIR / RULE / FILE。 */
    private String matchType;

    /** 匹配值，支持 * 通配。 */
    private String matchValue;

    /** 关联规则 ID，matchType=RULE 时必填。 */
    private String ruleId;

    /** 申请理由。 */
    private String reason;

    /** 生效天数，1-180。 */
    private Integer effectiveDays;
}
