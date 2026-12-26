package com.codesentry.service.rpt;

/**
 * 单项目单日问题聚合数值：五级分布、闭环状态分布与当日新增数。
 * <p>口径说明：等级分布与 {@code open} 只统计未闭环状态（OPEN/REOPENED）；
 * {@code fixed}/{@code closed} 按当日 updated_at 落入当天的 FIXED/CLOSED 问题计数；
 * 实体 {@code rpt_project_daily} 没有独立的问题总数列，{@code total} 取 open+fixed+closed。</p>
 */
public record DailyNumbers(long critical, long high, long medium, long low, long info,
                           long open, long fixed, long closed, long falsePositive, long waived, long newCount) {

    /** 当日问题总数：未闭环 + 当日修复 + 当日关闭（误报/豁免无对应存储列，不计入）。 */
    public long total() {
        return open + fixed + closed + falsePositive + waived;
    }

    /** 全零数值，用于没有任何问题的日期。 */
    public static DailyNumbers zero() {
        return new DailyNumbers(0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L);
    }
}
