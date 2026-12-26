package com.codesentry.service.sch;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codesentry.common.api.PageQuery;
import com.codesentry.common.api.PageResult;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.event.ScanRequestedEvent;
import com.codesentry.common.util.IdGen;
import com.codesentry.common.util.JsonUtil;
import com.codesentry.dao.entity.RepoRepository;
import com.codesentry.dao.entity.ScanRun;
import com.codesentry.dao.entity.SysUser;
import com.codesentry.dao.entity.ScanRunFile;
import com.codesentry.dao.entity.ScanRunStage;
import com.codesentry.dao.entity.ScanTask;
import com.codesentry.dao.entity.SysConfig;
import com.codesentry.dao.entity.SysProject;
import com.codesentry.dao.mapper.RepoRepositoryMapper;
import com.codesentry.dao.mapper.ScanRunFileMapper;
import com.codesentry.dao.mapper.ScanRunMapper;
import com.codesentry.dao.mapper.ScanRunStageMapper;
import com.codesentry.dao.mapper.ScanTaskMapper;
import com.codesentry.dao.mapper.SysConfigMapper;
import com.codesentry.dao.mapper.SysProjectMapper;
import com.codesentry.service.iam.ProjectGuard;
import com.codesentry.service.iam.support.AuditLogWriter;
import com.codesentry.service.iam.support.Pages;
import com.codesentry.service.sch.support.SerialNoService;
import com.codesentry.service.sch.view.RunFileView;
import com.codesentry.service.sch.view.RunLogView;
import com.codesentry.service.sch.view.RunStageView;
import com.codesentry.service.sch.view.RunTriggerView;
import com.codesentry.service.sch.view.RunView;
import com.codesentry.common.enums.Enums;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import com.codesentry.dao.entity.IssIssue;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 扫描执行服务：触发扫描（创建 QUEUED 执行记录并发布 {@link ScanRequestedEvent}）、
 * 执行记录查询、阶段/文件明细与取消。
 * <p>调度约束：同一仓库同时只允许一个 QUEUED/RUNNING 的执行记录（否则 CS-SCH-3002）；
 * 全局并发数受 sys_config.engine.max-concurrency 或配置 codesentry.engine.max-concurrency 限制
 * （超限 CS-SCH-3003）。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RunService {

    /** 活跃执行状态。 */
    private static final Set<String> ACTIVE_STATUSES = Set.of("QUEUED", "RUNNING");

    /** 执行状态全集，用于列表过滤校验。 */
    private static final Set<String> RUN_STATUSES = Set.of("QUEUED", "RUNNING", "SUCCESS", "FAILED", "TIMEOUT",
            "CANCELED");

    /** 并发上限的配置键（sys_config）。 */
    private static final String CONFIG_KEY_MAX_CONCURRENCY = "engine.max-concurrency";

    /** 默认并发上限。 */
    private static final int DEFAULT_MAX_CONCURRENCY = 4;

    /** 默认超时时间（秒）。 */
    private static final int DEFAULT_TIMEOUT_SECONDS = 3600;

    private final ScanRunMapper runMapper;
    private final ScanTaskMapper taskMapper;
    private final ScanRunStageMapper stageMapper;
    private final ScanRunFileMapper fileMapper;
    private final RepoRepositoryMapper repoMapper;
    private final SysProjectMapper projectMapper;
    private final SysConfigMapper configMapper;
    private final TaskService taskService;
    private final ProjectGuard projectGuard;
    private final SerialNoService serialNoService;

    /** 用户 Mapper：列表展示发起人姓名。 */
    private final com.codesentry.dao.mapper.SysUserMapper sysUserMapper;

    /** 执行明细日志 Mapper。 */
    private final com.codesentry.dao.mapper.ScanRunLogMapper runLogMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditLogWriter auditLogWriter;

    /** 问题 Mapper：仅用于统计本次执行的等级分布。 */
    private final com.codesentry.dao.mapper.IssIssueMapper issueMapper;

    /** 配置项兜底并发上限，sys_config 未配置时使用。 */
    @Value("${codesentry.engine.max-concurrency:4}")
    private int configuredMaxConcurrency;

    /**
     * 手动触发扫描：创建 QUEUED 执行记录、发布扫描请求事件并立即返回 runId。
     */
    @Transactional(rollbackFor = Exception.class)
    public RunTriggerView trigger(Long taskId) {
        ScanTask task = taskService.requireTask(taskId);
        projectGuard.check(task.getProjectId());
        if (task.getEnabled() == null || task.getEnabled() == 0) {
            throw BizException.invalid("任务已停用，无法触发扫描");
        }
        ScanRun run = createRun(task, "MANUAL", task.getBranch(), null, null);
        auditLogWriter.record("SCH", "RUN_TRIGGER", "SCAN_RUN", String.valueOf(run.getId()), "SUCCESS",
                Map.of("taskId", String.valueOf(taskId), "runNo", run.getRunNo(), "triggerType", "MANUAL"));
        return RunTriggerView.of(run);
    }

    /**
     * 提交触发的扫描（Webhook 调用）：按仓库与分支匹配已有任务，无匹配任务时自动建提交触发任务。
     * <p>Webhook 为仓库侧系统调用，没有登录态，因此不做用户数据范围校验，
     * 只校验仓库与项目归属一致性。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public RunTriggerView triggerCommit(Long projectId, Long repoId, String repoName, String branch,
                                        String beforeCommit, String afterCommit) {
        if (projectId == null || repoId == null) {
            throw BizException.invalid("项目 ID 与仓库 ID 不能为空");
        }
        RepoRepository repo = repoMapper.selectById(repoId);
        if (repo == null) {
            throw new BizException(ErrorCodes.SYS_NOT_FOUND, "仓库不存在");
        }
        if (!repo.getProjectId().equals(projectId)) {
            throw new BizException(ErrorCodes.SCH_SCOPE_INVALID, "仓库不属于推送事件声明的项目");
        }
        String targetBranch = branch == null || branch.isBlank() ? repo.getDefaultBranch() : branch.trim();
        ScanTask task = findCommitTask(projectId, repoId, repoName, targetBranch);
        ScanRun run = createRun(task, "COMMIT", targetBranch, beforeCommit, afterCommit);
        auditLogWriter.record("SCH", "RUN_TRIGGER", "SCAN_RUN", String.valueOf(run.getId()), "SUCCESS",
                Map.of("repoId", String.valueOf(repoId), "runNo", run.getRunNo(), "triggerType", "COMMIT"));
        return RunTriggerView.of(run);
    }

    /**
     * 取消执行：仅 QUEUED/RUNNING 可取消，否则返回 CS-SCH-3004。
     */
    @Transactional(rollbackFor = Exception.class)
    public RunView cancel(Long runId) {
        ScanRun run = requireRun(runId);
        projectGuard.check(run.getProjectId());
        if (!ACTIVE_STATUSES.contains(run.getStatus())) {
            throw new BizException(ErrorCodes.SCH_RUN_NOT_CANCELABLE, "仅排队或执行中的扫描可取消");
        }
        run.setStatus("CANCELED");
        run.setStage("CANCELED");
        run.setFinishedAt(LocalDateTime.now());
        runMapper.updateById(run);
        auditLogWriter.record("SCH", "RUN_CANCEL", "SCAN_RUN", String.valueOf(runId), "SUCCESS",
                Map.of("runNo", String.valueOf(run.getRunNo())));
        return RunView.of(run, null, null, null);
    }

    /**
     * 分页查询执行记录，支持 projectId/repoId/taskId/status 与编号关键字过滤。
     */
    public PageResult<RunView> list(PageQuery query, Long projectId, Long repoId, Long taskId, String status) {
        Page<ScanRun> page = Pages.of(query);
        LambdaQueryWrapper<ScanRun> wrapper = new LambdaQueryWrapper<>();
        if (projectId != null) {
            projectGuard.check(projectId);
            wrapper.eq(ScanRun::getProjectId, projectId);
        } else {
            Set<Long> allowed = projectGuard.accessibleProjectIds();
            if (allowed != null) {
                if (allowed.isEmpty()) {
                    return Pages.empty(query);
                }
                wrapper.in(ScanRun::getProjectId, allowed);
            }
        }
        if (repoId != null) {
            wrapper.eq(ScanRun::getRepoId, repoId);
        }
        if (taskId != null) {
            wrapper.eq(ScanRun::getTaskId, taskId);
        }
        if (status != null && !status.isBlank()) {
            String value = status.trim().toUpperCase();
            if (!RUN_STATUSES.contains(value)) {
                throw BizException.invalid("status 仅支持 QUEUED/RUNNING/SUCCESS/FAILED/TIMEOUT/CANCELED");
            }
            wrapper.eq(ScanRun::getStatus, value);
        }
        String keyword = query == null ? null : query.getKeyword();
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(ScanRun::getRunNo, kw).or().like(ScanRun::getBranch, kw));
        }
        wrapper.orderByDesc(ScanRun::getCreatedAt);
        runMapper.selectPage(page, wrapper);
        Map<Long, String> taskNames = taskNames(page.getRecords());
        Map<Long, String> projectNames = projectNames(page.getRecords());
        Map<Long, String> repoNames = repoNames(page.getRecords());
        Map<Long, String> userNames = userNames(page.getRecords());
        Map<Long, String> runTypes = runTypes(page.getRecords());
        Map<Long, Map<String, Long>> severityByRun = severityCountsOf(page.getRecords());
        return Pages.toResult(page, run -> {
            RunView view = RunView.of(run, taskNames.get(run.getTaskId()),
                    projectNames.get(run.getProjectId()), repoNames.get(run.getRepoId()));
            view.setCreatorName(userNames.get(run.getCreatedBy()));
            view.setRunType(runTypes.getOrDefault(run.getId(), "RERUN"));
            Map<String, Long> severity = severitySnapshotOf(run);
            if (severity == null) {
                severity = severityByRun.get(run.getId());
                view.setSeveritySnapshot(false);
            } else {
                view.setSeveritySnapshot(true);
            }
            view.setSeverityCounts(severity == null ? emptySeverityCounts() : severity);
            return view;
        });
    }

    /**
     * 读取执行记录详情。
     */
    public RunView get(Long runId) {
        ScanRun run = requireRun(runId);
        projectGuard.check(run.getProjectId());
        ScanTask task = run.getTaskId() == null ? null : taskMapper.selectById(run.getTaskId());
        SysProject project = run.getProjectId() == null ? null : projectMapper.selectById(run.getProjectId());
        RepoRepository repo = run.getRepoId() == null ? null : repoMapper.selectById(run.getRepoId());
        RunView view = RunView.of(run, task == null ? null : task.getName(),
                project == null ? null : project.getName(), repo == null ? null : repo.getName());
        Map<String, Long> detailSeverity = severitySnapshotOf(run);
        view.setSeveritySnapshot(detailSeverity != null);
        if (detailSeverity == null) {
            detailSeverity = severityCountsOf(runId);
        }
        view.setSeverityCounts(detailSeverity);
        view.setStatusCounts(statusCountsOf(runId));
        view.setRunType(runTypeOf(run));
        view.setLogs(runLogViews(runId));
        return view;
    }

    /** 按等级统计本次执行的问题数；查询失败不影响详情页主流程。 */
    private java.util.Map<String, Long> severityCountsOf(Long runId) {
        java.util.Map<String, Long> counts = new java.util.LinkedHashMap<>();
        for (Enums.Severity severity : Enums.Severity.values()) {
            counts.put(severity.name(), 0L);
        }
        try {
            java.util.List<java.util.Map<String, Object>> rows = issueMapper.selectMaps(
                    new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<com.codesentry.dao.entity.IssIssue>()
                            .select("severity AS severity", "COUNT(*) AS cnt")
                            .and(w -> w.eq("run_id", runId).or().eq("last_run_id", runId))
                            .groupBy("severity"));
            for (java.util.Map<String, Object> row : rows) {
                Object key = row.get("severity") == null ? row.get("SEVERITY") : row.get("severity");
                Object value = row.get("cnt") == null ? row.get("CNT") : row.get("cnt");
                if (key == null || value == null) {
                    continue;
                }
                counts.put(String.valueOf(key).toUpperCase(java.util.Locale.ROOT),
                        ((Number) value).longValue());
            }
        } catch (RuntimeException e) {
            log.warn("统计执行 {} 的等级分布失败：{}", runId, e.getMessage());
        }
        return counts;
    }

    /** 按状态统计本次执行的问题数；查询失败不影响详情页主流程。 */
    private java.util.Map<String, Long> statusCountsOf(Long runId) {
        java.util.Map<String, Long> counts = new java.util.LinkedHashMap<>();
        for (Enums.IssueStatus status : Enums.IssueStatus.values()) {
            counts.put(status.name(), 0L);
        }
        try {
            java.util.List<java.util.Map<String, Object>> rows = issueMapper.selectMaps(
                    new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<com.codesentry.dao.entity.IssIssue>()
                            .select("status AS status", "COUNT(*) AS cnt")
                            .and(w -> w.eq("run_id", runId).or().eq("last_run_id", runId))
                            .groupBy("status"));
            for (java.util.Map<String, Object> row : rows) {
                Object key = row.get("status") == null ? row.get("STATUS") : row.get("status");
                Object value = row.get("cnt") == null ? row.get("CNT") : row.get("cnt");
                if (key == null || value == null) {
                    continue;
                }
                counts.put(String.valueOf(key).toUpperCase(java.util.Locale.ROOT),
                        ((Number) value).longValue());
            }
        } catch (RuntimeException e) {
            log.warn("统计执行 {} 的状态分布失败：{}", runId, e.getMessage());
        }
        return counts;
    }

    /**
     * 分页查询执行阶段明细，按阶段顺序号升序。
     */
    public PageResult<RunStageView> stages(Long runId, PageQuery query) {
        ScanRun run = requireRun(runId);
        projectGuard.check(run.getProjectId());
        Page<ScanRunStage> page = Pages.of(query);
        stageMapper.selectPage(page, new LambdaQueryWrapper<ScanRunStage>()
                .eq(ScanRunStage::getRunId, runId)
                .orderByAsc(ScanRunStage::getSeqNo));
        return Pages.toResult(page, RunStageView::of);
    }

    /**
     * 分页查询执行文件明细，支持文件路径关键字与状态过滤。
     */
    public PageResult<RunFileView> files(Long runId, PageQuery query, String status) {
        ScanRun run = requireRun(runId);
        projectGuard.check(run.getProjectId());
        Page<ScanRunFile> page = Pages.of(query);
        LambdaQueryWrapper<ScanRunFile> wrapper = new LambdaQueryWrapper<ScanRunFile>()
                .eq(ScanRunFile::getRunId, runId);
        String keyword = query == null ? null : query.getKeyword();
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like(ScanRunFile::getFilePath, keyword.trim());
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(ScanRunFile::getStatus, status.trim().toUpperCase());
        }
        wrapper.orderByAsc(ScanRunFile::getFilePath);
        fileMapper.selectPage(page, wrapper);
        return Pages.toResult(page, RunFileView::of);
    }

    /**
     * 读取执行日志：引擎日志写入工作目录，本接口按契约返回空数组，由引擎侧后续补齐。
     */
    public List<RunLogView> logs(Long runId) {
        ScanRun run = requireRun(runId);
        projectGuard.check(run.getProjectId());
        return runLogViews(runId);
    }

    /** 读取执行明细日志（scan_run_log），按顺序号升序。 */
    private List<RunLogView> runLogViews(Long runId) {
        List<com.codesentry.dao.entity.ScanRunLog> logs = runLogMapper.selectList(
                new LambdaQueryWrapper<com.codesentry.dao.entity.ScanRunLog>()
                        .eq(com.codesentry.dao.entity.ScanRunLog::getRunId, runId)
                        .orderByAsc(com.codesentry.dao.entity.ScanRunLog::getSeqNo)
                        .last("LIMIT 3000"));
        List<RunLogView> views = new ArrayList<>(logs.size());
        for (com.codesentry.dao.entity.ScanRunLog item : logs) {
            views.add(RunLogView.of(runId, item.getStageCode(), item.getLevel(),
                    item.getMessage(), item.getLoggedAt()));
        }
        return views;
    }

    /**
     * 校验执行记录存在，不存在抛 CS-SYS-1002。
     */
    public ScanRun requireRun(Long runId) {
        if (runId == null) {
            throw BizException.invalid("执行记录 ID 不能为空");
        }
        ScanRun run = runMapper.selectById(runId);
        if (run == null) {
            throw new BizException(ErrorCodes.SYS_NOT_FOUND, "执行记录不存在");
        }
        return run;
    }

    /**
     * 创建执行记录并发布扫描请求事件，调度前置校验（同仓库串行、全局并发）在此统一完成。
     */
    private ScanRun createRun(ScanTask task, String triggerType, String branch, String baseCommit, String headCommit) {
        ensureRepoSerial(task.getRepoId());
        ensureConcurrency();
        LocalDateTime now = LocalDateTime.now();
        ScanRun run = new ScanRun();
        run.setId(IdGen.nextId());
        run.setRunNo(serialNoService.nextRunNo());
        run.setTaskId(task.getId());
        run.setProjectId(task.getProjectId());
        run.setRepoId(task.getRepoId());
        run.setBranch(branch == null || branch.isBlank() ? "main" : branch.trim());
        run.setBaseCommit(baseCommit);
        run.setHeadCommit(headCommit);
        run.setScanScope(task.getScanScope() == null ? "INCREMENTAL" : task.getScanScope());
        run.setTriggerType(triggerType);
        run.setStatus("QUEUED");
        run.setStage("PENDING");
        run.setQueuedAt(now);
        run.setFileTotal(0);
        run.setFileScanned(0);
        run.setIssueTotal(0);
        run.setNewIssueTotal(0);
        run.setRuleSnapshotJson(buildSnapshotJson(task, branch, triggerType));
        runMapper.insert(run);
        // 事务内发布事件：检测模块监听后异步执行，接口立即返回 runId
        eventPublisher.publishEvent(new ScanRequestedEvent(run.getId(), run.getProjectId(), run.getRepoId()));
        log.info("创建扫描执行记录 runId={} runNo={} repoId={} triggerType={}",
                run.getId(), run.getRunNo(), run.getRepoId(), triggerType);
        return run;
    }

    /** 同仓库串行：存在排队或执行中的记录时拒绝。 */
    private void ensureRepoSerial(Long repoId) {
        Long active = runMapper.selectCount(new LambdaQueryWrapper<ScanRun>()
                .eq(ScanRun::getRepoId, repoId)
                .in(ScanRun::getStatus, ACTIVE_STATUSES));
        if (active != null && active > 0) {
            throw new BizException(ErrorCodes.SCH_RUN_CONFLICT, "该仓库存在排队或执行中的扫描，请稍后重试");
        }
    }

    /** 全局并发上限校验。 */
    private void ensureConcurrency() {
        int max = maxConcurrency();
        Long total = runMapper.selectCount(new LambdaQueryWrapper<ScanRun>()
                .in(ScanRun::getStatus, ACTIVE_STATUSES));
        if (total != null && total >= max) {
            throw new BizException(ErrorCodes.SCH_CONCURRENCY_LIMIT, "并发扫描数已达上限（" + max + "），请稍后重试");
        }
    }

    /** 读取并发上限：优先 sys_config，其次配置文件，最后兜底 4。 */
    private int maxConcurrency() {
        SysConfig config = configMapper.selectOne(new LambdaQueryWrapper<SysConfig>()
                .eq(SysConfig::getConfigKey, CONFIG_KEY_MAX_CONCURRENCY).last("limit 1"));
        if (config != null && config.getConfigValue() != null && !config.getConfigValue().isBlank()) {
            try {
                int value = Integer.parseInt(config.getConfigValue().trim());
                if (value > 0) {
                    return value;
                }
            } catch (NumberFormatException e) {
                log.warn("sys_config {} 取值非法：{}", CONFIG_KEY_MAX_CONCURRENCY, config.getConfigValue());
            }
        }
        return configuredMaxConcurrency > 0 ? configuredMaxConcurrency : DEFAULT_MAX_CONCURRENCY;
    }

    /** 匹配提交触发任务：优先同分支启用任务，其次同仓库任意启用任务，都没有则自动建任务。 */
    private ScanTask findCommitTask(Long projectId, Long repoId, String repoName, String branch) {
        ScanTask task = taskMapper.selectOne(new LambdaQueryWrapper<ScanTask>()
                .eq(ScanTask::getRepoId, repoId)
                .eq(ScanTask::getEnabled, 1)
                .eq(ScanTask::getBranch, branch)
                .orderByAsc(ScanTask::getPriority)
                .last("limit 1"));
        if (task != null) {
            return task;
        }
        task = taskMapper.selectOne(new LambdaQueryWrapper<ScanTask>()
                .eq(ScanTask::getRepoId, repoId)
                .eq(ScanTask::getEnabled, 1)
                .orderByAsc(ScanTask::getPriority)
                .last("limit 1"));
        if (task != null) {
            return task;
        }
        ScanTask created = new ScanTask();
        created.setId(IdGen.nextId());
        created.setTaskNo(serialNoService.nextTaskNo());
        created.setProjectId(projectId);
        created.setRepoId(repoId);
        created.setName((repoName == null || repoName.isBlank() ? "仓库" : repoName) + "-提交触发");
        created.setBranch(branch);
        created.setScanScope("INCREMENTAL");
        created.setTriggerType("COMMIT");
        created.setTimeoutSeconds(DEFAULT_TIMEOUT_SECONDS);
        created.setPriority(5);
        created.setEnabled(1);
        taskMapper.insert(created);
        log.info("提交触发自动创建扫描任务 taskId={} repoId={} branch={}", created.getId(), repoId, branch);
        return created;
    }

    /**
     * 生成规则快照 JSON：run 表的 rule_snapshot_json 非空，且其 $.hash 会写入生成列。
     */
    private String buildSnapshotJson(ScanTask task, String branch, String triggerType) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        String seed = task.getId() + "|" + branch + "|" + triggerType + "|" + task.getRuleSetId();
        snapshot.put("hash", AuditLogWriter.sha256(seed));
        snapshot.put("taskId", task.getId());
        snapshot.put("ruleSetId", task.getRuleSetId());
        snapshot.put("branch", branch);
        snapshot.put("scanScope", task.getScanScope());
        snapshot.put("triggerType", triggerType);
        snapshot.put("generatedAt", LocalDateTime.now().toString());
        snapshot.put("rules", List.of());
        return JsonUtil.toJson(snapshot);
    }



    /**
     * 读取执行记录上的等级快照；扫描结束时写入，历史执行（未采集）返回 null。
     * 快照五级之和为 0 且问题数大于 0 时视为未采集，交给实时统计兜底。
     */
    private Map<String, Long> severitySnapshotOf(ScanRun run) {
        int critical = run.getCriticalCnt() == null ? 0 : run.getCriticalCnt();
        int high = run.getHighCnt() == null ? 0 : run.getHighCnt();
        int medium = run.getMediumCnt() == null ? 0 : run.getMediumCnt();
        int low = run.getLowCnt() == null ? 0 : run.getLowCnt();
        int info = run.getInfoCnt() == null ? 0 : run.getInfoCnt();
        if (critical + high + medium + low + info == 0) {
            return null;
        }
        Map<String, Long> counts = emptySeverityCounts();
        counts.put("CRITICAL", (long) critical);
        counts.put("HIGH", (long) high);
        counts.put("MEDIUM", (long) medium);
        counts.put("LOW", (long) low);
        counts.put("INFO", (long) info);
        return counts;
    }

    /** 等级键集合，缺失等级补 0。 */
    private Map<String, Long> emptySeverityCounts() {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (Enums.Severity severity : Enums.Severity.values()) {
            counts.put(severity.name(), 0L);
        }
        return counts;
    }

    /**
     * 批量判定执行类型：同一任务（无任务时同一仓库）下最早的一次执行记为首扫，其余为重跑。
     * 只取当页数据，一次查询完成，避免逐条 count。
     */
    private Map<Long, String> runTypes(List<ScanRun> runs) {
        Map<Long, String> types = new HashMap<>();
        if (runs.isEmpty()) {
            return types;
        }
        Map<Long, java.time.LocalDateTime> earliest = new HashMap<>();
        for (ScanRun run : runs) {
            Long key = run.getTaskId() != null ? run.getTaskId() : -run.getRepoId();
            java.time.LocalDateTime time = run.getCreatedAt();
            if (time == null) {
                continue;
            }
            java.time.LocalDateTime current = earliest.get(key);
            if (current == null || time.isBefore(current)) {
                earliest.put(key, time);
            }
        }
        for (ScanRun run : runs) {
            Long key = run.getTaskId() != null ? run.getTaskId() : -run.getRepoId();
            java.time.LocalDateTime time = run.getCreatedAt();
            boolean first = time != null && time.equals(earliest.get(key));
            types.put(run.getId(), first ? "FIRST" : "RERUN");
        }
        return types;
    }

    /** 单次执行的类型判定。 */
    private String runTypeOf(ScanRun run) {
        Long count = runMapper.selectCount(new LambdaQueryWrapper<ScanRun>()
                .eq(run.getTaskId() != null, ScanRun::getTaskId, run.getTaskId())
                .eq(run.getTaskId() == null && run.getRepoId() != null, ScanRun::getRepoId, run.getRepoId())
                .lt(ScanRun::getCreatedAt, run.getCreatedAt() == null
                        ? java.time.LocalDateTime.now() : run.getCreatedAt()));
        return count == null || count == 0 ? "FIRST" : "RERUN";
    }

    /**
     * 批量统计当页各执行的问题等级分布。
     *
     * <p>一次执行的问题来自两部分：本次新增（{@code run_id = 执行ID}）与本次复现
     * （{@code last_run_id = 执行ID}）。同一问题若两者相同只计一次，因此各次执行
     * 都能得到自己当时的等级分布，而不是全部堆到最近一次执行上。</p>
     */
    private Map<Long, Map<String, Long>> severityCountsOf(List<ScanRun> runs) {
        Map<Long, Map<String, Long>> result = new HashMap<>();
        if (runs.isEmpty()) {
            return result;
        }
        for (ScanRun run : runs) {
            result.put(run.getId(), emptySeverityCounts());
        }
        Set<Long> ids = new HashSet<>(result.keySet());
        List<IssIssue> issues = issueMapper.selectList(new LambdaQueryWrapper<IssIssue>()
                .select(IssIssue::getRunId, IssIssue::getLastRunId, IssIssue::getSeverity)
                .and(w -> w.in(IssIssue::getRunId, ids).or().in(IssIssue::getLastRunId, ids)));
        for (IssIssue issue : issues) {
            if (issue.getSeverity() == null) {
                continue;
            }
            String severity = issue.getSeverity().toUpperCase(java.util.Locale.ROOT);
            Long firstRun = issue.getRunId();
            Long lastRun = issue.getLastRunId();
            // 首次发现计入首发执行，最近一次已是别的执行时再计入那次执行
            if (firstRun != null && ids.contains(firstRun)) {
                result.get(firstRun).merge(severity, 1L, Long::sum);
            }
            if (lastRun != null && ids.contains(lastRun) && !lastRun.equals(firstRun)) {
                result.get(lastRun).merge(severity, 1L, Long::sum);
            }
        }
        return result;
    }

    /** 批量读取发起人显示名，避免列表「发起人」列为空。 */
    private Map<Long, String> userNames(List<ScanRun> runs) {
        Set<Long> ids = runs.stream().map(ScanRun::getCreatedBy)
                .filter(id -> id != null && id > 0)
                .collect(java.util.stream.Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> names = new java.util.HashMap<>();
        for (SysUser user : sysUserMapper.selectBatchIds(ids)) {
            names.put(user.getId(),
                    user.getDisplayName() == null ? user.getUsername() : user.getDisplayName());
        }
        return names;
    }

    /** 批量读取任务名称。 */
    private Map<Long, String> taskNames(List<ScanRun> runs) {
        Map<Long, String> names = new HashMap<>();
        List<Long> ids = new ArrayList<>(runs.stream().map(ScanRun::getTaskId)
                .filter(Objects::nonNull).distinct().toList());
        if (ids.isEmpty()) {
            return names;
        }
        for (ScanTask task : taskMapper.selectBatchIds(ids)) {
            names.put(task.getId(), task.getName());
        }
        return names;
    }

    /** 批量读取项目名称。 */
    private Map<Long, String> projectNames(List<ScanRun> runs) {
        Map<Long, String> names = new HashMap<>();
        List<Long> ids = new ArrayList<>(runs.stream().map(ScanRun::getProjectId)
                .filter(Objects::nonNull).distinct().toList());
        if (ids.isEmpty()) {
            return names;
        }
        for (SysProject project : projectMapper.selectBatchIds(ids)) {
            names.put(project.getId(), project.getName());
        }
        return names;
    }

    /** 批量读取仓库名称。 */
    private Map<Long, String> repoNames(List<ScanRun> runs) {
        Map<Long, String> names = new HashMap<>();
        List<Long> ids = new ArrayList<>(runs.stream().map(ScanRun::getRepoId)
                .filter(Objects::nonNull).distinct().toList());
        if (ids.isEmpty()) {
            return names;
        }
        for (RepoRepository repo : repoMapper.selectBatchIds(ids)) {
            names.put(repo.getId(), repo.getName());
        }
        return names;
    }
}
