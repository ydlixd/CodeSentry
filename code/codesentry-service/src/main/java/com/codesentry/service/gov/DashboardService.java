package com.codesentry.service.gov;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codesentry.common.enums.Enums;
import com.codesentry.dao.entity.IssIssue;
import com.codesentry.dao.entity.IssIssueEvent;
import com.codesentry.dao.entity.SysUser;
import com.codesentry.dao.mapper.IssIssueEventMapper;
import com.codesentry.dao.mapper.IssIssueMapper;
import com.codesentry.dao.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 看板服务：提供问题总览、14 日趋势、责任人待办与规则热点统计，全部基于 iss_issue 聚合查询。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DashboardService {

    /** 日期格式。 */
    // add by ydlixd 20261210 已核对：DATE_FORMAT 是 Java DateTimeFormatter 常量，仅用于趋势图的日期键格式，不参与 SQL，与数据库方言无关（扫描误报）
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    /** 已修复事件类型。 */
    private static final List<String> FIXED_EVENT_TYPES = List.of("MARK_FIXED", "FIXED");

    /** 待办状态集合。 */
    private static final List<String> TODO_STATUS = List.of("OPEN", "REOPENED", "FIXED");

    private final IssIssueMapper issueMapper;
    private final IssIssueEventMapper issueEventMapper;

    /** 项目 Mapper：统计项目总数。 */
    private final com.codesentry.dao.mapper.SysProjectMapper projectMapper;

    /** 仓库 Mapper：统计仓库总数。 */
    private final com.codesentry.dao.mapper.RepoRepositoryMapper repoMapper;

    /** 数据范围守卫。 */
    private final com.codesentry.service.iam.ProjectGuard projectGuard;
    private final SysUserMapper sysUserMapper;

    /** 总览：问题总数、五级分布与状态分布。 */
    public DashboardOverview overview(Long projectId) {
        DashboardOverview overview = new DashboardOverview();
        Map<String, Long> severity = queryGroupCount("severity", "severity", projectId);
        Map<String, Long> status = queryGroupCount("status", "status", projectId);
        Map<String, Long> severityResult = new LinkedHashMap<>();
        long total = 0L;
        for (Enums.Severity item : Enums.Severity.values()) {
            long count = severity.getOrDefault(item.name(), 0L);
            severityResult.put(item.name(), count);
            total += count;
        }
        Map<String, Long> statusResult = new LinkedHashMap<>();
        for (Enums.IssueStatus item : Enums.IssueStatus.values()) {
            statusResult.put(item.name(), status.getOrDefault(item.name(), 0L));
        }
        overview.setTotal(total);
        overview.setProjectTotal(countProjects());
        overview.setRepoTotal(countRepos());
        overview.setSeverity(severityResult);
        overview.setStatus(statusResult);
        return overview;
    }

    /** 项目总数：管理员看全量，普通用户看可访问项目。 */
    private long countProjects() {
        com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<com.codesentry.dao.entity.SysProject> wrapper =
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<>();
        java.util.Set<Long> accessible = projectGuard.accessibleProjectIds();
        if (accessible != null) {
            if (accessible.isEmpty()) {
                return 0L;
            }
            wrapper.in(com.codesentry.dao.entity.SysProject::getId, accessible);
        }
        Long count = projectMapper.selectCount(wrapper);
        return count == null ? 0L : count;
    }

    /** 仓库总数：按可访问项目过滤。 */
    private long countRepos() {
        com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<com.codesentry.dao.entity.RepoRepository> wrapper =
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<>();
        java.util.Set<Long> accessible = projectGuard.accessibleProjectIds();
        if (accessible != null) {
            if (accessible.isEmpty()) {
                return 0L;
            }
            wrapper.in(com.codesentry.dao.entity.RepoRepository::getProjectId, accessible);
        }
        Long count = repoMapper.selectCount(wrapper);
        return count == null ? 0L : count;
    }

    /** 趋势：近 N 天的新增、修复与遗留问题数。 */
    public List<TrendPoint> trend(Long projectId, Integer days) {
        int span = days == null ? 14 : days;
        if (span < 1) {
            span = 1;
        }
        if (span > 90) {
            span = 90;
        }
        LocalDate end = LocalDate.now();
        LocalDate start = end.minusDays(span - 1L);
        LocalDateTime rangeStart = start.atStartOfDay();

        Map<String, Long> createdByDay = queryDayCount("first_found_at", projectId, rangeStart);
        Map<String, Long> fixedByDay = queryFixedByDay(rangeStart);

        long baseCreated = issueMapper.selectCount(new LambdaQueryWrapper<IssIssue>()
                .lt(IssIssue::getFirstFoundAt, rangeStart)
                .eq(projectId != null, IssIssue::getProjectId, projectId));
        // 事件表不含 project_id，修复趋势按全量事件统计（问题表仍按项目过滤）
        long baseFixed = issueEventMapper.selectCount(new LambdaQueryWrapper<IssIssueEvent>()
                .lt(IssIssueEvent::getCreatedAt, rangeStart)
                .in(IssIssueEvent::getEventType, FIXED_EVENT_TYPES));

        long cumulativeNew = baseCreated;
        long cumulativeFixed = baseFixed;
        List<TrendPoint> points = new ArrayList<>();
        for (LocalDate cursor = start; !cursor.isAfter(end); cursor = cursor.plusDays(1)) {
            String key = cursor.format(DATE_FORMAT);
            long newCount = createdByDay.getOrDefault(key, 0L);
            long fixedCount = fixedByDay.getOrDefault(key, 0L);
            cumulativeNew += newCount;
            cumulativeFixed += fixedCount;
            TrendPoint point = new TrendPoint();
            point.setDate(key);
            point.setNewCount(newCount);
            point.setFixedCount(fixedCount);
            point.setLeftover(Math.max(0L, cumulativeNew - cumulativeFixed));
            points.add(point);
        }
        return points;
    }

    /** 责任人待办：按责任人聚合未关闭问题。 */
    public List<OwnerTodo> owners(Long projectId) {
        QueryWrapper<IssIssue> wrapper = new QueryWrapper<>();
        wrapper.select("assignee_id AS assignee_id", "severity AS severity", "COUNT(*) AS cnt");
        wrapper.isNotNull("assignee_id");
        wrapper.in("status", TODO_STATUS);
        if (projectId != null) {
            wrapper.eq("project_id", projectId);
        }
        wrapper.groupBy("assignee_id", "severity");
        List<Map<String, Object>> rows = issueMapper.selectMaps(wrapper);

        Map<Long, OwnerTodo> index = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            Long assigneeId = pickLong(row, "assignee_id");
            if (assigneeId == null || assigneeId <= 0) {
                continue;
            }
            OwnerTodo todo = index.computeIfAbsent(assigneeId, key -> {
                OwnerTodo item = new OwnerTodo();
                item.setAssigneeId(key);
                return item;
            });
            long count = pickLong(row, "cnt") == null ? 0L : pickLong(row, "cnt");
            String severity = pickText(row, "severity");
            todo.setTotal(todo.getTotal() + count);
            switch (severity == null ? "" : severity.toUpperCase()) {
                case "CRITICAL" -> todo.setCritical(todo.getCritical() + count);
                case "HIGH" -> todo.setHigh(todo.getHigh() + count);
                case "MEDIUM" -> todo.setMedium(todo.getMedium() + count);
                case "LOW" -> todo.setLow(todo.getLow() + count);
                default -> todo.setInfo(todo.getInfo() + count);
            }
        }
        fillUserNames(index);
        List<OwnerTodo> result = new ArrayList<>(index.values());
        result.sort((left, right) -> Long.compare(right.getTotal(), left.getTotal()));
        return result;
    }

    /** 规则热点：按命中问题数倒序返回 Top N 规则。 */
    public List<RuleHotspot> topRules(Long projectId, Integer limit) {
        int size = limit == null ? 10 : limit;
        if (size < 1) {
            size = 1;
        }
        if (size > 50) {
            size = 50;
        }
        QueryWrapper<IssIssue> wrapper = new QueryWrapper<>();
        wrapper.select("rule_id AS rule_id", "MAX(rule_name) AS rule_name",
                "MAX(severity) AS severity", "COUNT(*) AS cnt");
        if (projectId != null) {
            wrapper.eq("project_id", projectId);
        }
        wrapper.groupBy("rule_id").orderByDesc("cnt");
        Page<Map<String, Object>> page = new Page<>(1, size);
        page.setSearchCount(false);
        List<Map<String, Object>> rows = issueMapper.selectMapsPage(page, wrapper).getRecords();
        List<RuleHotspot> hotspots = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            RuleHotspot hotspot = new RuleHotspot();
            hotspot.setRuleId(pickText(row, "rule_id"));
            hotspot.setRuleName(pickText(row, "rule_name"));
            hotspot.setSeverity(pickText(row, "severity"));
            Long count = pickLong(row, "cnt");
            hotspot.setCount(count == null ? 0L : count);
            hotspots.add(hotspot);
        }
        return hotspots;
    }

    /** 按单列分组的计数查询。 */
    private Map<String, Long> queryGroupCount(String column, String alias, Long projectId) {
        QueryWrapper<IssIssue> wrapper = new QueryWrapper<>();
        wrapper.select(column + " AS " + alias, "COUNT(*) AS cnt");
        if (projectId != null) {
            wrapper.eq("project_id", projectId);
        }
        wrapper.groupBy(column);
        Map<String, Long> result = new LinkedHashMap<>();
        for (Map<String, Object> row : issueMapper.selectMaps(wrapper)) {
            String key = pickText(row, alias);
            Long count = pickLong(row, "cnt");
            if (key != null) {
                result.put(key, count == null ? 0L : count);
            }
        }
        return result;
    }

    /** 按日期分组统计新增问题数。 */
    private Map<String, Long> queryDayCount(String column, Long projectId, LocalDateTime rangeStart) {
        QueryWrapper<IssIssue> wrapper = new QueryWrapper<>();
        wrapper.select("DATE(" + column + ") AS stat_date", "COUNT(*) AS cnt");
        wrapper.ge(column, rangeStart);
        if (projectId != null) {
            wrapper.eq("project_id", projectId);
        }
        wrapper.groupBy("DATE(" + column + ")");
        return parseDayCount(issueMapper.selectMaps(wrapper));
    }

    /** 按日期分组统计修复事件数，事件表无项目列，按全量统计。 */
    private Map<String, Long> queryFixedByDay(LocalDateTime rangeStart) {
        QueryWrapper<IssIssueEvent> wrapper = new QueryWrapper<>();
        wrapper.select("DATE(created_at) AS stat_date", "COUNT(*) AS cnt");
        wrapper.ge("created_at", rangeStart);
        wrapper.in("event_type", FIXED_EVENT_TYPES);
        wrapper.groupBy("DATE(created_at)");
        return parseDayCount(issueEventMapper.selectMaps(wrapper));
    }

    /** 解析日期分组结果。 */
    private Map<String, Long> parseDayCount(List<Map<String, Object>> rows) {
        Map<String, Long> result = new LinkedHashMap<>();
        if (rows == null) {
            return result;
        }
        for (Map<String, Object> row : rows) {
            Object dateValue = pickValue(row, "stat_date");
            Long count = pickLong(row, "cnt");
            if (dateValue == null) {
                continue;
            }
            String date = String.valueOf(dateValue);
            if (date.length() >= 10) {
                date = date.substring(0, 10);
            }
            result.merge(date, count == null ? 0L : count, Long::sum);
        }
        return result;
    }

    /** 补充责任人显示名。 */
    private void fillUserNames(Map<Long, OwnerTodo> index) {
        if (index.isEmpty()) {
            return;
        }
        List<SysUser> users = sysUserMapper.selectBatchIds(index.keySet());
        for (SysUser user : users) {
            OwnerTodo todo = index.get(user.getId());
            if (todo != null) {
                todo.setAssigneeName(user.getDisplayName() == null ? user.getUsername() : user.getDisplayName());
            }
        }
        for (OwnerTodo todo : index.values()) {
            if (todo.getAssigneeName() == null) {
                todo.setAssigneeName("用户 " + todo.getAssigneeId());
            }
        }
    }

    /** 读取指定列的文本值（忽略大小写）。 */
    private String pickText(Map<String, Object> row, String key) {
        Object value = pickValue(row, key);
        return value == null ? null : String.valueOf(value);
    }

    /** 读取指定列的数值。 */
    private Long pickLong(Map<String, Object> row, String key) {
        Object value = pickValue(row, key);
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 忽略大小写读取列值。 */
    private Object pickValue(Map<String, Object> row, String key) {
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
}
