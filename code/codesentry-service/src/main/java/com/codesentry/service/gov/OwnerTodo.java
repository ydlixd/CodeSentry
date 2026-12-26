package com.codesentry.service.gov;

import lombok.Data;

/**
 * 责任人待办：按责任人聚合的未关闭问题数量与等级分布。
 */
@Data
public class OwnerTodo {

    /** 责任人用户 ID。 */
    private Long assigneeId;

    /** 责任人显示名。 */
    private String assigneeName;

    /** 待办总数。 */
    private long total;

    /** 严重级数量。 */
    private long critical;

    /** 高危数量。 */
    private long high;

    /** 中危数量。 */
    private long medium;

    /** 低危数量。 */
    private long low;

    /** 提示级数量。 */
    private long info;
}
