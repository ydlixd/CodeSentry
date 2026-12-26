package com.codesentry.service.gov;

import lombok.Data;

/**
 * 趋势数据点：某日新增、修复与遗留问题数。
 */
@Data
public class TrendPoint {

    /** 统计日期，格式 yyyy-MM-dd。 */
    private String date;

    /** 当日新增问题数。 */
    private long newCount;

    /** 当日标记修复数。 */
    private long fixedCount;

    /** 截至当日的遗留（未修复）问题数。 */
    private long leftover;
}
