package com.codesentry.service.rpt;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.codesentry.common.error.BizException;
import com.codesentry.common.security.UserContext;
import com.codesentry.dao.entity.RptProjectDaily;
import com.codesentry.dao.mapper.RptProjectDailyMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 看板日数据服务：读取 {@code rpt_project_daily} 并补齐缺失日期。
 * <p>区间内缺失的日期按 {@code iss_issue} 实时计算（不写库），已聚合的日期直接用落库数值，
 * 因此接口在日聚合任务尚未执行时依然可用。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectDailyService {

    /** 单次请求最多实时补算的天数：更早的缺数日期不再实时计算，避免一次请求触发数十次聚合（I7 压测教训）。 */
    private static final int MAX_LIVE_FILL_DAYS = 3;

    /** 接口日期格式。 */
    // add by ydlixd 20261210 已核对：DATE_FORMAT 是 Java DateTimeFormatter 常量，仅用于接口日期参数与统计日键，不参与 SQL，与数据库方言无关（扫描误报）
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    /** 默认统计天数。 */
    private static final int DEFAULT_DAYS = 30;

    /** 允许的最大统计天数。 */
    private static final int MAX_DAYS = 365;

    private final RptProjectDailyMapper dailyMapper;
    private final ProjectDailyStats stats;
    private final ProjectDailyAggregator aggregator;

    /**
     * 查询近 N 天的日数据，按日期升序。
     *
     * @param projectId 项目 ID，为空表示全部项目汇总
     * @param days      天数，为空取 30，超出范围按 1~365 收敛
     * @return 日期升序的日数据列表，缺失日期实时补数
     */
    public List<ProjectDailyView> daily(Long projectId, Integer days) {
        int span = days == null ? DEFAULT_DAYS : Math.max(1, Math.min(days, MAX_DAYS));
        LocalDate end = LocalDate.now();
        LocalDate start = end.minusDays(span - 1L);

        List<RptProjectDaily> rows = dailyMapper.selectList(Wrappers.lambdaQuery(RptProjectDaily.class)
                .ge(RptProjectDaily::getStatDate, start)
                .le(RptProjectDaily::getStatDate, end)
                .eq(projectId != null, RptProjectDaily::getProjectId, projectId)
                .orderByAsc(RptProjectDaily::getStatDate));
        Map<LocalDate, long[]> merged = mergeByDate(rows);

        List<ProjectDailyView> result = new ArrayList<>(span);
        int liveFilled = 0;
        for (LocalDate cursor = start; !cursor.isAfter(end); cursor = cursor.plusDays(1L)) {
            String statDate = cursor.format(DATE_FORMAT);
            long[] values = merged.get(cursor);
            if (values == null) {
                // 落库缺失：仅最近 MAX_LIVE_FILL_DAYS 天实时计算，更早的返回零值（聚合任务会补数）
                if (liveFilled < MAX_LIVE_FILL_DAYS) {
                    liveFilled++;
                    result.add(ProjectDailyView.of(statDate, stats.compute(projectId, cursor)));
                } else {
                    result.add(new ProjectDailyView(statDate, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0));
                }
            } else {
                result.add(new ProjectDailyView(statDate, values[0], values[1], values[2], values[3], values[4],
                        values[5], values[6], values[7], values[8], values[10], values[11], values[9]));
            }
        }
        return result;
    }

    /**
     * 手动补数：仅系统管理员可执行，重新聚合指定日期并落库。
     *
     * @param date 统计日期，为空取当天
     * @return 处理的项目数
     */
    public int backfill(LocalDate date) {
        if (!UserContext.isAdmin()) {
            throw BizException.forbidden("仅系统管理员可触发日聚合补数");
        }
        return aggregator.aggregate(date);
    }

    /**
     * 按日期合并落库行（全部项目汇总时同一天会有多行），
     * 数组下标依次为 total/剩余字段，与 {@link ProjectDailyView} 构造参数顺序一致。
     */
    private Map<LocalDate, long[]> mergeByDate(List<RptProjectDaily> rows) {
        Map<LocalDate, long[]> merged = new HashMap<>();
        for (RptProjectDaily row : rows) {
            if (row.getStatDate() == null) {
                continue;
            }
            long[] values = merged.computeIfAbsent(row.getStatDate(), key -> new long[12]);
            long open = value(row.getOpenCnt());
            long fixed = value(row.getFixedCnt());
            long closed = value(row.getClosedCnt());
            long falsePositive = value(row.getFalsePositive());
            long waived = value(row.getWaived());
            values[0] += open + fixed + closed + falsePositive + waived;
            values[1] += value(row.getCriticalCnt());
            values[2] += value(row.getHighCnt());
            values[3] += value(row.getMediumCnt());
            values[4] += value(row.getLowCnt());
            values[5] += value(row.getInfoCnt());
            values[6] += open;
            values[7] += fixed;
            values[8] += closed;
            values[9] += value(row.getNewCnt());
            values[10] += falsePositive;
            values[11] += waived;
        }
        return merged;
    }

    /** 空值按 0 处理。 */
    private static long value(Integer number) {
        return number == null ? 0L : number;
    }
}
