package com.codesentry.service.rpt;

/**
 * 看板日数据视图：{@code GET /dashboard/daily} 的单日返回项。
 * <p>{@code statDate} 为 yyyy-MM-dd；{@code total} = open + fixed + closed + falsePositive + waived（完整口径）。</p>
 */
public record ProjectDailyView(String statDate, long total, long critical, long high, long medium, long low,
                               long info, long open, long fixed, long closed, long falsePositive, long waived,
                               long newCount) {

    /** 由聚合数值组装视图。 */
    public static ProjectDailyView of(String statDate, DailyNumbers numbers) {
        return new ProjectDailyView(statDate, numbers.total(), numbers.critical(), numbers.high(), numbers.medium(),
                numbers.low(), numbers.info(), numbers.open(), numbers.fixed(), numbers.closed(),
                numbers.falsePositive(), numbers.waived(), numbers.newCount());
    }
}
