package com.codesentry.service.iss;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codesentry.common.api.PageResult;
import com.codesentry.common.enums.Enums;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.security.UserContext;
import com.codesentry.common.util.IdGen;
import com.codesentry.dao.entity.IssIssue;
import com.codesentry.dao.entity.ScanRun;
import com.codesentry.dao.entity.ScanTask;
import com.codesentry.dao.entity.IssIssueComment;
import com.codesentry.dao.entity.IssIssueEvent;
import com.codesentry.dao.entity.IssIssueRetest;
import com.codesentry.dao.entity.IssWaiver;
import com.codesentry.dao.entity.SysUser;
import com.codesentry.dao.mapper.IssIssueCommentMapper;
import com.codesentry.dao.mapper.IssIssueEventMapper;
import com.codesentry.dao.mapper.IssIssueMapper;
import com.codesentry.dao.mapper.IssIssueRetestMapper;
import com.codesentry.dao.mapper.IssWaiverMapper;
import com.codesentry.dao.mapper.SysUserMapper;
import com.codesentry.service.contract.ContractTypes;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 问题闭环服务：提供列表、详情、指派、修复、误报、豁免、复测、重开与关闭能力。
 * <p>所有状态变更统一经 {@link IssueStateMachine}，并受结果级黑白名单约束：
 * 黑名单禁止豁免与误报（CS-ISS-5014），白名单在列表与详情标记 suppressed。</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class IssueService {

    /** 分页总数缓存：键为筛选条件签名，有效期 60 秒。 */
    private final java.util.Map<String, CachedTotal> countCache =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** 总数缓存有效期。 */
    private static final long COUNT_TTL_MS = 60_000L;

    /** 总数缓存项。 */
    private record CachedTotal(long total, long loadedAt) {
    }

    /** 豁免理由最小长度。 */
    private static final int MIN_REASON_LENGTH = 10;

    /** 问题编号日期前缀格式。 */
    // add by ydlixd 20261210 已核对：DATE_FORMAT 是 Java DateTimeFormatter 常量，仅用于生成问题/豁免编号前缀，不参与 SQL，与数据库方言无关（扫描误报）
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final IssIssueMapper issueMapper;
    private final IssIssueEventMapper issueEventMapper;
    private final IssIssueRetestMapper issueRetestMapper;
    private final IssWaiverMapper waiverMapper;
    private final IssIssueCommentMapper commentMapper;
    private final SysUserMapper sysUserMapper;

    /** 项目 Mapper：详情页展示项目名。 */
    private final com.codesentry.dao.mapper.SysProjectMapper projectMapper;

    /** 仓库 Mapper：详情页展示仓库名。 */
    private final com.codesentry.dao.mapper.RepoRepositoryMapper repoMapper;

    /** 执行记录 Mapper：按任务过滤与展示任务名。 */
    private final com.codesentry.dao.mapper.ScanRunMapper scanRunMapper;

    /** 扫描任务 Mapper：展示任务名。 */
    private final com.codesentry.dao.mapper.ScanTaskMapper scanTaskMapper;
    private final IssueStateMachine stateMachine;

    /** 项目数据范围守卫。 */
    private final com.codesentry.service.iam.ProjectGuard projectGuard;

    /** 结果级名单匹配器可选注入：res 模块未就绪时按无名单处理。 */
    private final ObjectProvider<ContractTypes.ExclusionMatcher> exclusionMatcherProvider;

    /**
     * 分页查询问题列表，支持项目、执行记录、等级多选、状态、规则、语言、责任人、路径与关键字筛选。
     */
    public PageResult<IssueRow> list(IssueQuery query) {
        IssueQuery condition = query == null ? new IssueQuery() : query;
        String status = trimToNull(condition.getStatus());
        if (status != null && !validIssueStatus(status)) {
            throw BizException.invalid("问题状态不合法：" + status);
        }
        LambdaQueryWrapper<IssIssue> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(condition.getProjectId() != null, IssIssue::getProjectId, condition.getProjectId());
        applyDataScope(wrapper, condition.getProjectId());
        wrapper.and(condition.getRunId() != null, w -> w.eq(IssIssue::getRunId, condition.getRunId())
                .or().eq(IssIssue::getLastRunId, condition.getRunId()));
        applyTaskFilter(wrapper, condition.getTaskId());
        List<String> severities = normalizeSeverities(condition.getSeverity());
        if (!severities.isEmpty()) {
            wrapper.in(IssIssue::getSeverity, severities);
        }
        wrapper.eq(status != null, IssIssue::getStatus, status);
        wrapper.eq(trimToNull(condition.getRuleId()) != null, IssIssue::getRuleId, trimToNull(condition.getRuleId()));
        wrapper.eq(trimToNull(condition.getLanguage()) != null, IssIssue::getLanguage,
                trimToNull(condition.getLanguage()));
        wrapper.eq(condition.getAssigneeId() != null, IssIssue::getAssigneeId, condition.getAssigneeId());
        wrapper.like(trimToNull(condition.getFilePath()) != null, IssIssue::getFilePath,
                trimToNull(condition.getFilePath()));
        String keyword = trimToNull(condition.getKeyword());
        if (keyword != null) {
            wrapper.and(w -> w.like(IssIssue::getIssueNo, keyword)
                    .or().like(IssIssue::getRuleName, keyword)
                    .or().like(IssIssue::getFilePath, keyword)
                    .or().like(IssIssue::getCodeSnippet, keyword));
        }
        wrapper.orderByDesc(IssIssue::getLastFoundAt).orderByDesc(IssIssue::getCreatedAt);

        // 分页总数缓存 60 秒：COUNT(*) 在十万级项目上是主要开销，深分页重复统计会把接口拖到秒级
        String countKey = wrapper.getSqlSegment() + "|" + wrapper.getParamNameValuePairs();
        CachedTotal cached = countCache.get(countKey);
        Long cachedTotal = cached != null && System.currentTimeMillis() - cached.loadedAt < COUNT_TTL_MS
                ? cached.total : null;
        long total;
        Page<IssIssue> pageRequest = new Page<>(condition.getPage(), condition.getSize());
        pageRequest.setSearchCount(cachedTotal == null);
        Page<IssIssue> page = issueMapper.selectPage(pageRequest, wrapper);
        if (cachedTotal != null) {
            total = cachedTotal;
        } else {
            total = page.getTotal();
            countCache.put(countKey, new CachedTotal(total, System.currentTimeMillis()));
        }
        List<IssueRow> rows = page.getRecords().stream().map(this::toRow).collect(Collectors.toList());
        fillProjectAndTask(rows);
        return PageResult.of(total, (int) page.getCurrent(), (int) page.getSize(), rows);
    }

    /** 查询问题详情，聚合豁免、复测、事件、评论与可执行流转。 */
    public IssueDetailView detail(Long id) {
        IssIssue issue = load(id);
        IssueDetailView view = new IssueDetailView();
        view.setIssue(issue);
        ContractTypes.ExclusionVerdict verdict = verdictOf(issue);
        view.setSuppressed(verdict == ContractTypes.ExclusionVerdict.WHITE);
        view.setBlackProtected(verdict == ContractTypes.ExclusionVerdict.BLACK);
        view.setWaiver(latestWaiver(id));
        view.setRetests(issueRetestMapper.selectList(new LambdaQueryWrapper<IssIssueRetest>()
                .eq(IssIssueRetest::getIssueId, id)
                .orderByDesc(IssIssueRetest::getRetestNo)));
        view.setEvents(issueEventMapper.selectList(new LambdaQueryWrapper<IssIssueEvent>()
                .eq(IssIssueEvent::getIssueId, id)
                .orderByDesc(IssIssueEvent::getCreatedAt)));
        view.setComments(commentMapper.selectList(new LambdaQueryWrapper<IssIssueComment>()
                .eq(IssIssueComment::getIssueId, id)
                .orderByDesc(IssIssueComment::getCreatedAt)));
        view.setAllowedTransitions(new ArrayList<>(stateMachine.allowedTargets(issue.getStatus())));
        fillNames(issue, view);
        return view;
    }

    /** 填充项目与仓库名称，查询失败时保持为空由前端回退显示 ID。 */
    private void fillNames(IssIssue issue, IssueDetailView view) {
        try {
            if (issue.getProjectId() != null) {
                com.codesentry.dao.entity.SysProject project = projectMapper.selectById(issue.getProjectId());
                if (project != null) {
                    view.setProjectName(project.getName());
                }
            }
            if (issue.getRepoId() != null && issue.getRepoId() > 0) {
                com.codesentry.dao.entity.RepoRepository repo = repoMapper.selectById(issue.getRepoId());
                if (repo != null) {
                    view.setRepoName(repo.getName());
                }
            }
        } catch (RuntimeException e) {
            log.warn("填充问题 {} 的项目/仓库名称失败：{}", issue.getId(), e.getMessage());
        }
    }

    /**
     * 任务维度过滤：取该任务的全部执行记录，问题按首发或最近一次执行命中即算。
     * 任务不存在或无执行记录时用恒假条件，避免退化成返回全量。
     */
    private void applyTaskFilter(LambdaQueryWrapper<IssIssue> wrapper, Long taskId) {
        if (taskId == null) {
            return;
        }
        java.util.List<Long> runIds = scanRunMapper.selectList(new LambdaQueryWrapper<ScanRun>()
                        .select(ScanRun::getId)
                        .eq(ScanRun::getTaskId, taskId))
                .stream().map(ScanRun::getId).toList();
        if (runIds.isEmpty()) {
            wrapper.eq(IssIssue::getRunId, -1L);
            return;
        }
        wrapper.and(w -> w.in(IssIssue::getRunId, runIds).or().in(IssIssue::getLastRunId, runIds));
    }

    /**
     * 数据范围过滤：指定项目时校验访问权；未指定项目时限定到当前用户可访问的项目集合。
     * 管理员与审计员不受限（accessibleProjectIds 返回 null 表示全量）。
     */
    private void applyDataScope(LambdaQueryWrapper<IssIssue> wrapper, Long projectId) {
        if (projectId != null) {
            projectGuard.check(projectId);
            return;
        }
        java.util.Set<Long> accessible = projectGuard.accessibleProjectIds();
        if (accessible == null) {
            return;
        }
        if (accessible.isEmpty()) {
            // 没有任何可访问项目：用恒假条件避免越权返回全量数据
            wrapper.eq(IssIssue::getProjectId, -1L);
            return;
        }
        wrapper.in(IssIssue::getProjectId, accessible);
    }

    /** 分页查询问题的流转事件。 */
    public PageResult<IssIssueEvent> events(Long id, int page, int size) {
        load(id);
        LambdaQueryWrapper<IssIssueEvent> wrapper = new LambdaQueryWrapper<IssIssueEvent>()
                .eq(IssIssueEvent::getIssueId, id)
                .orderByDesc(IssIssueEvent::getCreatedAt);
        Page<IssIssueEvent> result = issueEventMapper.selectPage(new Page<>(Math.max(page, 1), clampSize(size)), wrapper);
        return PageResult.of(result.getTotal(), (int) result.getCurrent(), (int) result.getSize(),
                result.getRecords());
    }

    /** 分页查询豁免申请。 */
    public PageResult<IssWaiver> waivers(Long projectId, String status, int page, int size) {
        LambdaQueryWrapper<IssWaiver> wrapper = new LambdaQueryWrapper<IssWaiver>()
                .eq(projectId != null, IssWaiver::getProjectId, projectId)
                .eq(trimToNull(status) != null, IssWaiver::getStatus, trimToNull(status))
                .orderByDesc(IssWaiver::getCreatedAt);
        Page<IssWaiver> result = waiverMapper.selectPage(new Page<>(Math.max(page, 1), clampSize(size)), wrapper);
        return PageResult.of(result.getTotal(), (int) result.getCurrent(), (int) result.getSize(),
                result.getRecords());
    }

    /** 指派责任人，不改变问题状态但记事件与审计。 */
    @Transactional(rollbackFor = Exception.class)
    public IssIssue assign(Long id, Long assigneeId) {
        if (assigneeId == null) {
            throw BizException.invalid("责任人不能为空");
        }
        SysUser user = sysUserMapper.selectById(assigneeId);
        if (user == null) {
            throw BizException.invalid("责任人不存在：" + assigneeId);
        }
        IssIssue issue = load(id);
        issue.setAssigneeId(assigneeId);
        issueMapper.updateById(issue);
        stateMachine.recordEvent(issue, "ASSIGN", Enums.AuditAction.ASSIGN,
                "指派给 " + user.getDisplayName(), Map.of("assigneeId", assigneeId), operator());
        return issue;
    }

    /** 标记修复，允许 OPEN / REOPENED 流转到 FIXED。 */
    @Transactional(rollbackFor = Exception.class)
    public IssIssue fix(Long id, String remark, String commitId) {
        IssIssue issue = load(id);
        Map<String, Object> payload = new LinkedHashMap<>();
        String commit = trimToNull(commitId);
        if (commit != null) {
            payload.put("commitId", commit);
        }
        String note = trimToNull(remark) == null ? "标记修复" : remark.trim();
        stateMachine.transit(issue, Enums.IssueStatus.FIXED, "MARK_FIXED", Enums.AuditAction.FIX,
                operator(), note, payload.isEmpty() ? null : payload);
        issueMapper.updateById(issue);
        return issue;
    }

    /** 标记误报，理由不少于 10 字，命中黑名单时拒绝（CS-ISS-5014）。 */
    @Transactional(rollbackFor = Exception.class)
    public IssIssue falsePositive(Long id, String reason) {
        String text = requireReason(reason, "误报理由");
        IssIssue issue = load(id);
        assertNotBlacklisted(issue, "标记误报");
        stateMachine.transit(issue, Enums.IssueStatus.FALSE_POSITIVE, "FALSE_POSITIVE",
                Enums.AuditAction.FALSE_POSITIVE, operator(), text, Map.of("reason", text));
        issueMapper.updateById(issue);
        return issue;
    }

    /** 申请豁免：创建 PENDING 状态的 iss_waiver，审批通过后问题流转 WAIVED。 */
    @Transactional(rollbackFor = Exception.class)
    public IssWaiver applyWaiver(Long id, String reason, Integer days, String fixPlan) {
        String text = requireReason(reason, "豁免理由");
        int duration = days == null ? 0 : days;
        if (duration < 1 || duration > 365) {
            throw BizException.invalid("豁免天数必须在 1 到 365 之间");
        }
        IssIssue issue = load(id);
        assertNotBlacklisted(issue, "申请豁免");
        Long pending = waiverMapper.selectCount(new LambdaQueryWrapper<IssWaiver>()
                .eq(IssWaiver::getIssueId, id)
                .in(IssWaiver::getStatus, "PENDING", "APPROVED"));
        if (pending != null && pending > 0) {
            throw BizException.of(ErrorCodes.ISS_WAIVER_EXISTS, "该问题已存在待审批或生效中的豁免申请");
        }
        LocalDateTime now = LocalDateTime.now();
        IssWaiver waiver = new IssWaiver();
        waiver.setId(IdGen.nextId());
        waiver.setWaiverNo("W" + LocalDate.now().format(DATE_FORMAT)
                + String.format("%04d", Math.abs(waiver.getId() % 10000)));
        waiver.setIssueId(id);
        waiver.setProjectId(issue.getProjectId());
        waiver.setApplicantId(operator());
        waiver.setReason(text);
        // iss_waiver.fix_plan 为 NOT NULL，未填写时落空串，避免插入失败
        String plan = trimToNull(fixPlan);
        waiver.setFixPlan(plan == null ? "" : plan);
        waiver.setEffectiveFrom(now);
        waiver.setEffectiveTo(now.plusDays(duration));
        waiver.setStatus("PENDING");
        waiverMapper.insert(waiver);
        stateMachine.recordEvent(issue, "WAIVE", Enums.AuditAction.WAIVE,
                "申请豁免：" + text, Map.of("waiverId", waiver.getId(), "days", duration,
                        "decision", "PENDING"), operator());
        return waiver;
    }

    /** 豁免审批：通过则问题流转 WAIVED 并生效，驳回仅记录事件。 */
    @Transactional(rollbackFor = Exception.class)
    public IssWaiver decideWaiver(Long waiverId, boolean approve, String remark) {
        IssWaiver waiver = waiverMapper.selectById(waiverId);
        if (waiver == null) {
            throw BizException.notFound("豁免申请");
        }
        if (!"PENDING".equals(waiver.getStatus())) {
            throw BizException.invalid("该豁免申请已处理，当前状态：" + waiver.getStatus());
        }
        IssIssue issue = load(waiver.getIssueId());
        String note = trimToNull(remark);
        if (approve) {
            assertNotBlacklisted(issue, "豁免");
            stateMachine.transit(issue, Enums.IssueStatus.WAIVED, "WAIVE", Enums.AuditAction.WAIVE,
                    operator(), note == null ? "豁免审批通过" : note,
                    Map.of("waiverId", waiver.getId(), "decision", "APPROVED"));
            issue.setWaiverId(waiver.getId());
            issueMapper.updateById(issue);
            waiver.setStatus("APPROVED");
        } else {
            waiver.setStatus("REJECTED");
            stateMachine.recordEvent(issue, "WAIVE", Enums.AuditAction.WAIVE,
                    note == null ? "豁免审批驳回" : note,
                    Map.of("waiverId", waiver.getId(), "decision", "REJECTED"), operator());
        }
        waiver.setApproverId(operator());
        waiver.setApproveRemark(note);
        waiverMapper.updateById(waiver);
        return waiver;
    }

    /** 重新打开问题，同时作废生效中的豁免。 */
    @Transactional(rollbackFor = Exception.class)
    public IssIssue reopen(Long id, String remark) {
        IssIssue issue = load(id);
        String note = trimToNull(remark) == null ? "重新打开问题" : remark.trim();
        stateMachine.transit(issue, Enums.IssueStatus.REOPENED, "REOPEN", Enums.AuditAction.REOPEN,
                operator(), note, null);
        if (issue.getWaiverId() != null) {
            revokeWaiver(issue.getWaiverId());
            issue.setWaiverId(null);
        }
        issueMapper.updateById(issue);
        return issue;
    }

    /** 关闭问题，仅允许 FIXED 流转到 CLOSED。 */
    @Transactional(rollbackFor = Exception.class)
    public IssIssue close(Long id, String remark) {
        IssIssue issue = load(id);
        String note = trimToNull(remark) == null ? "关闭问题" : remark.trim();
        stateMachine.transit(issue, Enums.IssueStatus.CLOSED, "CLOSE", Enums.AuditAction.CLOSE,
                operator(), note, null);
        issueMapper.updateById(issue);
        return issue;
    }

    /** 发起或查询复测：已存在复测记录时直接返回最近一条，否则创建 PENDING 记录。 */
    @Transactional(rollbackFor = Exception.class)
    public IssIssueRetest retest(Long id) {
        IssIssue issue = load(id);
        List<IssIssueRetest> history = issueRetestMapper.selectList(new LambdaQueryWrapper<IssIssueRetest>()
                .eq(IssIssueRetest::getIssueId, id)
                .orderByDesc(IssIssueRetest::getRetestNo));
        if (!history.isEmpty()) {
            return history.get(0);
        }
        IssIssueRetest retest = new IssIssueRetest();
        retest.setId(IdGen.nextId());
        retest.setIssueId(id);
        retest.setRunId(issue.getLastRunId());
        retest.setRetestNo(history.size() + 1);
        retest.setStatus("PENDING");
        retest.setHitCount(null);
        issueRetestMapper.insert(retest);
        issue.setRetestCount((issue.getRetestCount() == null ? 0 : issue.getRetestCount()) + 1);
        issueMapper.updateById(issue);
        stateMachine.recordEvent(issue, "RETEST", null, "发起复测", Map.of("retestId", retest.getId()), operator());
        return retest;
    }

    /** 批量操作：ASSIGN / FALSE_POSITIVE / CLOSE，逐条执行并汇总失败明细。 */
    @Transactional(rollbackFor = Exception.class)
    public BatchResult batch(String action, List<Long> ids, Long assigneeId, String reason) {
        String act = action == null ? "" : action.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("ASSIGN", "FALSE_POSITIVE", "CLOSE").contains(act)) {
            throw BizException.invalid("不支持的批量动作：" + action);
        }
        if (ids == null || ids.isEmpty()) {
            throw BizException.invalid("问题 ID 列表不能为空");
        }
        if ("ASSIGN".equals(act) && assigneeId == null) {
            throw BizException.invalid("批量指派必须指定责任人");
        }
        if ("FALSE_POSITIVE".equals(act)) {
            requireReason(reason, "误报理由");
        }
        BatchResult result = new BatchResult();
        for (Long id : ids) {
            if (id == null) {
                result.fail(null, ErrorCodes.SYS_PARAM_INVALID, "问题 ID 不能为空");
                continue;
            }
            try {
                // add by ydlixd 20261210 已核对：本 switch 已含 default 分支（未知动作按批量关闭处理），无需补充（扫描误报）
                switch (act) {
                    case "ASSIGN" -> assign(id, assigneeId);
                    case "FALSE_POSITIVE" -> falsePositive(id, reason);
                    default -> close(id, "批量关闭");
                }
                result.success();
            } catch (BizException e) {
                result.fail(id, e.getCode(), e.getMessage());
            } catch (RuntimeException e) {
                log.warn("批量操作 {} 处理问题 {} 失败：{}", act, id, e.getMessage());
                result.fail(id, ErrorCodes.SYS_INTERNAL, e.getMessage());
            }
        }
        return result;
    }

    /** 问题实体转列表行并标注名单命中情况。 */
    private IssueRow toRow(IssIssue issue) {
        IssueRow row = new IssueRow();
        BeanUtils.copyProperties(issue, row); // codesentry:ignore CS-SKILL-107 —— 由实体复制到视图对象，源为目标实体，不存在外部可控的属性注入
        ContractTypes.ExclusionVerdict verdict = verdictOf(issue);
        row.setSuppressed(verdict == ContractTypes.ExclusionVerdict.WHITE);
        row.setBlackProtected(verdict == ContractTypes.ExclusionVerdict.BLACK);
        return row;
    }

    /**
     * 批量填充项目名与任务名：一次查项目、一次查执行记录、一次查任务，避免 N+1。
     */
    private void fillProjectAndTask(List<IssueRow> rows) {
        if (rows.isEmpty()) {
            return;
        }
        try {
            java.util.Set<Long> projectIds = rows.stream().map(IssIssue::getProjectId)
                    .filter(id -> id != null && id > 0).collect(Collectors.toSet());
            java.util.Map<Long, String> projectNames = new java.util.HashMap<>();
            if (!projectIds.isEmpty()) {
                for (com.codesentry.dao.entity.SysProject project
                        : projectMapper.selectBatchIds(projectIds)) {
                    projectNames.put(project.getId(), project.getName());
                }
            }

            // 以最近一次执行（lastRunId 优先）定位任务，保证展示的是"这条问题属于哪个任务"
            java.util.Set<Long> runIds = rows.stream()
                    .map(row -> row.getLastRunId() == null ? row.getRunId() : row.getLastRunId())
                    .filter(id -> id != null && id > 0).collect(Collectors.toSet());
            java.util.Map<Long, Long> runTaskIds = new java.util.HashMap<>();
            if (!runIds.isEmpty()) {
                for (ScanRun run : scanRunMapper.selectBatchIds(runIds)) {
                    if (run.getTaskId() != null) {
                        runTaskIds.put(run.getId(), run.getTaskId());
                    }
                }
            }
            java.util.Set<Long> taskIds = new java.util.HashSet<>(runTaskIds.values());
            java.util.Map<Long, String> taskNames = new java.util.HashMap<>();
            if (!taskIds.isEmpty()) {
                for (ScanTask task : scanTaskMapper.selectBatchIds(taskIds)) {
                    taskNames.put(task.getId(), task.getName());
                }
            }

            for (IssueRow row : rows) {
                row.setProjectName(projectNames.get(row.getProjectId()));
                Long runId = row.getLastRunId() == null ? row.getRunId() : row.getLastRunId();
                Long taskId = runId == null ? null : runTaskIds.get(runId);
                row.setTaskId(taskId);
                row.setTaskName(taskId == null ? null : taskNames.get(taskId));
            }
        } catch (RuntimeException e) {
            log.warn("填充问题列表的项目/任务名称失败：{}", e.getMessage());
        }
    }

    /** 查询问题最近一次豁免申请。 */
    private IssWaiver latestWaiver(Long issueId) {
        List<IssWaiver> list = waiverMapper.selectList(new LambdaQueryWrapper<IssWaiver>()
                .eq(IssWaiver::getIssueId, issueId)
                .orderByDesc(IssWaiver::getCreatedAt));
        return list.isEmpty() ? null : list.get(0);
    }

    /** 作废指定豁免。 */
    private void revokeWaiver(Long waiverId) {
        IssWaiver waiver = waiverMapper.selectById(waiverId);
        if (waiver == null) {
            return;
        }
        waiver.setStatus("REVOKED");
        waiverMapper.updateById(waiver);
    }

    /** 命中黑名单时抛出 CS-ISS-5014。 */
    private void assertNotBlacklisted(IssIssue issue, String actionLabel) {
        if (verdictOf(issue) == ContractTypes.ExclusionVerdict.BLACK) {
            throw BizException.of(ErrorCodes.ISS_PROTECTED_BY_BLACKLIST,
                    "该问题命中黑名单保护，禁止" + actionLabel);
        }
    }

    /** 调用名单匹配器获取判定结果，未安装或异常时按无名单处理。 */
    private ContractTypes.ExclusionVerdict verdictOf(IssIssue issue) {
        ContractTypes.ExclusionMatcher matcher = exclusionMatcherProvider.getIfAvailable();
        if (matcher == null) {
            return ContractTypes.ExclusionVerdict.NONE;
        }
        try {
            ContractTypes.ExclusionVerdict verdict = matcher.match(issue.getProjectId(), issue.getId(),
                    issue.getFingerprint(), issue.getFilePath(), issue.getRuleId());
            return verdict == null ? ContractTypes.ExclusionVerdict.NONE : verdict;
        } catch (RuntimeException e) {
            log.warn("名单匹配失败，问题 {} 按无名单处理：{}", issue.getId(), e.getMessage());
            return ContractTypes.ExclusionVerdict.NONE;
        }
    }

    /** 加载问题，不存在时抛 CS-SYS-1002。 */
    private IssIssue load(Long id) {
        if (id == null) {
            throw BizException.invalid("问题 ID 不能为空");
        }
        IssIssue issue = issueMapper.selectById(id);
        if (issue == null) {
            throw BizException.of(ErrorCodes.SYS_NOT_FOUND, "问题不存在：" + id);
        }
        return issue;
    }

    /** 校验理由长度，不足时抛 CS-ISS-5004。 */
    private String requireReason(String reason, String label) {
        String text = trimToNull(reason);
        if (text == null || text.length() < MIN_REASON_LENGTH) {
            throw BizException.of(ErrorCodes.ISS_REASON_REQUIRED, label + "不少于 " + MIN_REASON_LENGTH + " 个字符");
        }
        return text;
    }

    /** 校验问题状态是否属于枚举。 */
    private boolean validIssueStatus(String status) {
        for (Enums.IssueStatus item : Enums.IssueStatus.values()) {
            if (item.name().equalsIgnoreCase(status)) {
                return true;
            }
        }
        return false;
    }

    /** 规范化等级多选过滤值。 */
    private List<String> normalizeSeverities(List<String> severities) {
        if (severities == null) {
            return List.of();
        }
        return severities.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(item -> !item.isEmpty())
                .collect(Collectors.toList());
    }

    /** 当前操作人 ID。 */
    private Long operator() {
        Long userId = UserContext.currentUserId();
        return userId == null ? 0L : userId;
    }

    /** 每页条数兜底。 */
    private int clampSize(int size) {
        if (size < 1) {
            return 20;
        }
        return Math.min(size, 200);
    }

    /** 空白字符串转 null。 */
    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String text = value.trim();
        return text.isEmpty() ? null : text;
    }
}
