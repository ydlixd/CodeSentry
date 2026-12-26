package com.codesentry.service.rul;

import lombok.Data;

/**
 * 规则列表查询条件：语言、维度、等级、关键字与启停状态筛选。
 */
@Data
public class RuleQuery {

    /** 语言。 */
    private String language;

    /** 检测维度。 */
    private String category;

    /** 风险等级。 */
    private String severity;

    /** 引擎编码。 */
    private String engineCode;

    /** 启停状态：1 启用 0 停用。 */
    private Integer status;

    /** 关键字，匹配规则 ID、名称与说明。 */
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
