package com.codesentry.service.rpt;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codesentry.dao.entity.IssIssue;
import com.codesentry.dao.mapper.IssIssueMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 日聚合数值计算器：以 {@code iss_issue} 为准统计某项目（可为全部项目）的问题分布。
 *
 * <p>口径说明：open / fixed / closed / falsePositive / waived 以及等级分布均为"日终存量"，
 * 与 {@code rpt_project_daily} 的 total = open+fixed+closed+falsePositive+waived 恒等式一致；
 * newCount 为当日新增（first_found_at 落在当天）。</p>
 *
 * <p>性能说明：存量统计用「一次 GROUP BY status + 一次 GROUP BY severity」，并按项目缓存 30 秒。
 * 看板实时补数会对缺失日期逐日调用，缓存避免 N 天 × 5 次聚合把数据库打满（I7 压测发现的问题）。</p>
 */
@Component
@RequiredArgsConstructor
public class ProjectDailyStats {

    /** 未闭环状态集合：这些状态计入日终开放数与等级分布。 */
    private static final List<String> ACTIVE_STATUS = List.of("OPEN", "REOPENED");

    /** 快照缓存有效期（毫秒）。 */
    private static final long CACHE_TTL_MS = 30_000L;

    private final IssIssueMapper issueMapper;

    private final Map<Long, CachedSnapshot> cache = new ConcurrentHashMap<>();

    /** 单飞锁：同一项目的并发请求只让一个线程真正查询，其余等待缓存。 */
    private final Map<Long, Object> locks = new ConcurrentHashMap<>();

    /**
     * 统计给定日期的聚合数值。
     *
     * @param projectId 项目 ID，为空表示全部未删除项目
     * @param date      统计日期，为空取当天（存量口径下历史日期与当天一致）
     * @return 当日聚合数值
     */
    public DailyNumbers compute(Long projectId, LocalDate date) {
        LocalDate statDate = date == null ? LocalDate.now() : date;
        LocalDateTime start = statDate.atStartOfDay();
        LocalDateTime end = statDate.plusDays(1L).atStartOfDay();

        Snapshot snapshot = snapshot(projectId);
        long critical = snapshot.severity.getOrDefault("CRITICAL", 0L);
        long high = snapshot.severity.getOrDefault("HIGH", 0L);
        long medium = snapshot.severity.getOrDefault("MEDIUM", 0L);
        long low = snapshot.severity.getOrDefault("LOW", 0L);
        long info = snapshot.severity.getOrDefault("INFO", 0L);
        long open = snapshot.status.getOrDefault("OPEN", 0L) + snapshot.status.getOrDefault("REOPENED", 0L);
        long fixed = snapshot.status.getOrDefault("FIXED", 0L);
        long closed = snapshot.status.getOrDefault("CLOSED", 0L);
        long falsePositive = snapshot.status.getOrDefault("FALSE_POSITIVE", 0L);
        long waived = snapshot.status.getOrDefault("WAIVED", 0L);

        Long created = issueMapper.selectCount(new LambdaQueryWrapper<IssIssue>()
                .ge(IssIssue::getFirstFoundAt, start)
                .lt(IssIssue::getFirstFoundAt, end)
                .eq(projectId != null, IssIssue::getProjectId, projectId));
        long newCount = created == null ? 0L : created;
        return new DailyNumbers(critical, high, medium, low, info, open, fixed, closed,
                falsePositive, waived, newCount);
    }

    /** 读取（或刷新）项目快照：一次 status 分组 + 一次 severity 分组；同项目并发只算一次。 */
    private Snapshot snapshot(Long projectId) {
        long cacheKey = projectId == null ? -1L : projectId;
        long now = System.currentTimeMillis();
        CachedSnapshot cached = cache.get(cacheKey);
        if (cached != null && now - cached.loadedAt < CACHE_TTL_MS) {
            return cached.snapshot;
        }
        Object lock = locks.computeIfAbsent(cacheKey, key -> new Object());
        synchronized (lock) {
            CachedSnapshot again = cache.get(cacheKey);
            long ts = System.currentTimeMillis();
            if (again != null && ts - again.loadedAt < CACHE_TTL_MS) {
                return again.snapshot;
            }
            Map<String, Long> status = groupCount(projectId, "status");
            Map<String, Long> severity = groupCount(projectId, "severity", ACTIVE_STATUS);
            Snapshot snapshot = new Snapshot(status, severity);
            cache.put(cacheKey, new CachedSnapshot(snapshot, ts));
            return snapshot;
        }
    }

    /** 分组计数；statusFilter 非空时只统计这些状态（用于开放问题的等级分布）。 */
    private Map<String, Long> groupCount(Long projectId, String column, List<String> statusFilter) {
        QueryWrapper<IssIssue> wrapper = new QueryWrapper<>();
        wrapper.select(column + " AS k", "COUNT(*) AS cnt");
        if (projectId != null) {
            wrapper.eq("project_id", projectId);
        }
        if (statusFilter != null && !statusFilter.isEmpty()) {
            wrapper.in("status", statusFilter);
        }
        wrapper.groupBy(column);
        Map<String, Long> result = new HashMap<>();
        for (Map<String, Object> row : issueMapper.selectMaps(wrapper)) {
            Object key = pick(row, "k");
            if (key == null) {
                continue;
            }
            result.put(String.valueOf(key).toUpperCase(Locale.ROOT), toLong(pick(row, "cnt")));
        }
        return result;
    }

    private Map<String, Long> groupCount(Long projectId, String column) {
        return groupCount(projectId, column, null);
    }

    /** 忽略大小写读取查询结果的列值。 */
    private static Object pick(Map<String, Object> row, String key) {
        if (row == null) {
            return null;
        }
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(key)) {
                return entry.getValue();
            }
        }
        return null;
    }

    /** 转 long；null 归零。 */
    private static long toLong(Object value) {
        if (value == null) {
            return 0L;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    /** 项目维度快照。 */
    private record Snapshot(Map<String, Long> status, Map<String, Long> severity) {
    }

    /** 带加载时间的缓存项。 */
    private record CachedSnapshot(Snapshot snapshot, long loadedAt) {
    }
}
