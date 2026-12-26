package com.codesentry.service.rul;

import lombok.Data;

/**
 * 规则级黑白名单查询条件。
 */
@Data
public class RuleExclusionQuery {

    /** 项目 ID。 */
    private Long projectId;

    /** 规则 ID。 */
    private String ruleId;

    /** WHITE / BLACK。 */
    private String exclusionType;

    /** PATH / DIR / RULE / FILE。 */
    private String matchType;

    /** ACTIVE / EXPIRED / REVOKED。 */
    private String status;

    /** 关键字，匹配匹配值与理由。 */
    private String keyword;

    /** 页码。 */
    private int page = 1;

    /** 每页条数。 */
    private int size = 20;

    public int getPage() {
        return Math.max(page, 1);
    }

    public int getSize() {
        if (size < 1) {
            return 20;
        }
        return Math.min(size, 200);
    }
}
