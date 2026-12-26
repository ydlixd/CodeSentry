package com.codesentry.service.det;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.codesentry.common.enums.Enums;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.event.ScanRequestedEvent;
import com.codesentry.common.util.IdGen;
import com.codesentry.common.util.JsonUtil;
import com.codesentry.dao.entity.IssDataflowRef;
import com.codesentry.dao.entity.IssIssue;
import com.codesentry.dao.entity.RepoRepository;
import com.codesentry.dao.entity.ScanRun;
import com.codesentry.dao.entity.ScanRunFile;
import com.codesentry.dao.entity.ScanRunStage;
import com.codesentry.dao.entity.ScanTask;
import com.codesentry.dao.mapper.IssDataflowRefMapper;
import com.codesentry.dao.mapper.IssIssueMapper;
import com.codesentry.dao.mapper.RepoRepositoryMapper;
import com.codesentry.dao.mapper.ScanRunMapper;
import com.codesentry.dao.mapper.ScanTaskMapper;
import com.codesentry.engine.EngineAdapter;
import com.codesentry.engine.EngineTimeoutException;
import com.codesentry.engine.FileRef;
import com.codesentry.engine.Finding;
import com.codesentry.engine.RuleSpec;
import com.codesentry.engine.ScanContext;
import com.codesentry.engine.builtin.BuiltinRegexEngine;
import com.codesentry.service.gate.GateService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 扫描执行器：监听 ScanRequestedEvent 异步执行完整检测流水线。
 * <p>流程：更新 RUNNING → 定位工作目录 → 遍历文件与语言识别 → 加载规则 → 引擎分析 →
 * 归一化去重 → 写 iss_issue / scan_run_file → 七阶段记录 → 统计更新 scan_run → 发布审计事件 → 自动门禁。</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ScanExecutor {

    private final ScanRunMapper scanRunMapper;
    private final ScanTaskMapper scanTaskMapper;
    private final RepoRepositoryMapper repoRepositoryMapper;
    private final List<EngineAdapter> engineAdapters;
    private final ScanFileCollector fileCollector;
    private final ScanRuleLoader ruleLoader;
    private final ResultNormalizer normalizer;
    private final IssueBatchWriter issueBatchWriter;
    private final ScanFileWriter scanFileWriter;
    private final ScanRunStageRecorder stageRecorder;
    private final ScanAuditPublisher auditPublisher;
    private final ApplicationEventPublisher eventPublisher;
    private final IncrementalScopeResolver scopeResolver;
    private final IgnoreCommentFilter ignoreCommentFilter;

    /** 工作区准备：本地目录直用，远程仓库真正克隆/更新。 */
    private final RepoWorkspacePreparer repoWorkspacePreparer;

    /** 明细日志：写入 scan_run_log，供详情页执行日志展示。 */
    private final ScanRunLogger runLogger;

    /** 执行 ID → 工作区目录缓存，执行结束后清理。 */
    private final java.util.Map<Long, Path> workspaceCache = new java.util.concurrent.ConcurrentHashMap<>();
    private final IssIssueMapper issueMapper;
    private final IssDataflowRefMapper dataflowRefMapper;

    /** 门禁服务可选注入，用于扫描成功后自动判定。 */
    private final ObjectProvider<GateService> gateServiceProvider;

    /** 站内信：扫描完成后推送给发起人。 */
    private final com.codesentry.service.ntf.NotificationService notificationService;

    /** 工作目录根路径。 */
    @Value("${codesentry.engine.workspace:./data/workspace}")
    private String workspaceRoot;

    /** 单文件大小上限（KB）。 */
    @Value("${codesentry.engine.max-file-size-kb:1024}")
    private int maxFileSizeKb;

    /** 单次扫描文件数上限。 */
    @Value("${codesentry.engine.max-files:20000}")
    private int maxFiles;

    /** 单引擎超时（秒）。 */
    @Value("${codesentry.engine.timeout-seconds:300}")
    private int timeoutSeconds;

    /** 引擎运行模式：auto / semgrep / builtin / all。 */
    @Value("${codesentry.engine.runtime:auto}")
    private String engineRuntime;

    /** 默认排除路径：测试代码、测试固件、样例与规则库数据文件。 */
    @Value("${codesentry.scan.default-excludes:}")
    private String defaultExcludes;

    /** 增量扫描集合上限。 */
    @Value("${codesentry.scan.incremental.max-files:300}")
    private int incrementalMaxFiles;

    /** 一跳扩散文件上限。 */
    @Value("${codesentry.scan.incremental.max-expand:200}")
    private int incrementalMaxExpand;

    /** 监听扫描请求事件，异步执行。必须在发布方事务提交后触发，否则异步线程读不到刚插入的执行记录。 */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Async
    public void onScanRequested(ScanRequestedEvent event) {
        if (event == null || event.getRunId() == null) {
            return;
        }
        try {
            execute(event.getRunId());
        } catch (RuntimeException e) {
            log.error("扫描执行异常，runId={}", event.getRunId(), e);
        }
    }

    /** 执行一次扫描；仅 QUEUED 状态会真正执行，保证事件重复投递时幂等。 */
    public void execute(Long runId) { // codesentry:ignore CS-JAVA-METRIC-015 —— 扫描主流程 7 阶段编排，拆分会让阶段顺序与异常处理分散
        ScanRun run = scanRunMapper.selectById(runId);
        if (run == null) {
            log.warn("扫描执行记录 {} 不存在，忽略请求", runId);
            return;
        }
        if (!Enums.RunStatus.QUEUED.name().equals(run.getStatus())) {
            log.info("扫描执行记录 {} 状态为 {}，跳过重复执行", runId, run.getStatus());
            return;
        }
        LocalDateTime startedAt = LocalDateTime.now();
        run.setStatus(Enums.RunStatus.RUNNING.name());
        run.setStartedAt(startedAt);
        run.setStage(ScanRunStageRecorder.STAGE_PULL);
        scanRunMapper.updateById(run);
        Map<String, ScanRunStage> stages = stageRecorder.init(run);
        try {
            executeStages(run, stages);
        } catch (EngineTimeoutException e) {
            log.warn("扫描 {} 引擎超时：{}", runId, e.getMessage());
            fail(run, stages, Enums.RunStatus.TIMEOUT, run.getStage(), ErrorCodes.DET_ENGINE_TIMEOUT,
                    e.getMessage());
        } catch (BizException e) {
            log.warn("扫描 {} 业务异常：{} {}", runId, e.getCode(), e.getMessage());
            fail(run, stages, Enums.RunStatus.FAILED, run.getStage(), e.getCode(), e.getMessage());
        } catch (RuntimeException e) {
            workspaceCache.remove(runId);
            log.error("扫描 {} 执行失败", runId, e);
            fail(run, stages, Enums.RunStatus.FAILED, run.getStage(), ErrorCodes.SYS_INTERNAL,
                    e.getClass().getSimpleName() + "：" + e.getMessage());
        }
    }

    /** 按七阶段顺序执行检测流水线。 */
    private void executeStages(ScanRun run, Map<String, ScanRunStage> stages) {
        // 1 拉取代码（本地工作目录定位）
        stageRecorder.start(stages, ScanRunStageRecorder.STAGE_PULL);
        ScanTask task = run.getTaskId() == null ? null : scanTaskMapper.selectById(run.getTaskId());
        runLogger.info(run.getId(), ScanRunStageRecorder.STAGE_PULL,
                "开始执行 %s：任务「%s」，范围 %s，触发方式 %s，分支 %s",
                run.getRunNo(),
                task == null ? "未命名任务" : task.getName(),
                run.getScanScope(), run.getTriggerType(),
                run.getBranch() == null ? "默认" : run.getBranch());
        long pullStart = System.currentTimeMillis();
        Path workspace = resolveWorkspace(run);
        runLogger.info(run.getId(), ScanRunStageRecorder.STAGE_PULL,
                "工作目录就绪：%s（耗时 %d ms）", workspace, System.currentTimeMillis() - pullStart);
        stageRecorder.finish(stages, ScanRunStageRecorder.STAGE_PULL,
                detail("workspace", workspace.toString()));
        run.setStage(ScanRunStageRecorder.STAGE_PARSE);
        scanRunMapper.updateById(run);

        // 2 文件解析与收集
        stageRecorder.start(stages, ScanRunStageRecorder.STAGE_PARSE);
        String excludePatterns = mergeExcludes(task == null ? null : task.getPathExclude());
        if (excludePatterns != null && !excludePatterns.isBlank()) {
            runLogger.info(run.getId(), ScanRunStageRecorder.STAGE_PARSE,
                    "排除规则 %d 条：%s", excludePatterns.split(",").length, excludePatterns);
        }
        long parseStart = System.currentTimeMillis();
        ScanFileCollector.Collected collected = fileCollector.collect(workspace, maxFiles, maxFileSizeKb,
                task == null ? null : task.getPathInclude(), excludePatterns);
        runLogger.info(run.getId(), ScanRunStageRecorder.STAGE_PARSE,
                "文件收集完成：遍历 %d，纳入分析 %d，跳过 %d（耗时 %d ms）",
                collected.getVisited(), collected.getAnalyzed().size(), collected.getSkipped().size(),
                System.currentTimeMillis() - parseStart);
        Map<String, Long> skipStats = collected.getSkipped().stream()
                .collect(Collectors.groupingBy(item -> item.getSkipReason() == null
                                ? "UNKNOWN" : item.getSkipReason(),
                        LinkedHashMap::new, Collectors.counting()));
        if (!skipStats.isEmpty()) {
            runLogger.info(run.getId(), ScanRunStageRecorder.STAGE_PARSE, "跳过原因分布：%s", skipStats);
        }

        // 2.1 增量扫描：解析变更集合与一跳扩散，裁剪待分析文件
        IncrementalScopeResolver.Scope scope = null;
        if (Enums.ScanScope.INCREMENTAL.name().equalsIgnoreCase(run.getScanScope())) {
            ScanRun lastSuccess = scanRunMapper.selectOne(new LambdaQueryWrapper<ScanRun>()
                    .eq(ScanRun::getRepoId, run.getRepoId())
                    .eq(ScanRun::getStatus, Enums.RunStatus.SUCCESS.name())
                    .isNotNull(ScanRun::getFinishedAt)
                    .orderByDesc(ScanRun::getFinishedAt)
                    .last("limit 1"));
            String base = run.getBaseCommit();
            if ((base == null || base.isBlank()) && lastSuccess != null) {
                base = lastSuccess.getHeadCommit();
            }
            scope = scopeResolver.resolve(workspace, base, run.getHeadCommit(),
                    lastSuccess == null ? null : lastSuccess.getFinishedAt(),
                    incrementalMaxFiles, incrementalMaxExpand);
            run.setBaseCommit(scope.getBaseCommit());
            run.setHeadCommit(scope.getHeadCommit());

            // 数据流反向扩散：变更涉及的符号若出现在既有问题的数据流轨迹中，把该问题所在文件一并纳入扫描
            if (!scope.getSymbols().isEmpty()) {
                List<String> symbols = new ArrayList<>(scope.getSymbols());
                Set<String> related = new LinkedHashSet<>();
                for (int i = 0; i < symbols.size(); i += 200) {
                    List<String> chunk = symbols.subList(i, Math.min(i + 200, symbols.size()));
                    List<IssDataflowRef> refs = dataflowRefMapper.selectList(
                            new LambdaQueryWrapper<IssDataflowRef>()
                                    .eq(IssDataflowRef::getProjectId, run.getProjectId())
                                    .in(IssDataflowRef::getSymbol, chunk));
                    for (IssDataflowRef ref : refs) {
                        if (ref.getFilePath() != null && !scope.getScanSet().contains(ref.getFilePath())) {
                            related.add(ref.getFilePath());
                        }
                    }
                }
                if (!related.isEmpty()) {
                    scope = scope.withAdditionalFiles(related, "数据流关联 " + related.size() + " 个文件");
                    log.info("增量扫描 {}：数据流符号命中 {} 条既有问题，追加 {} 个关联文件",
                            run.getId(), scope.getSymbols().size(), related.size());
                }
            }

            Set<String> allowed = scope.getScanSet();
            List<ScanFileCollector.CollectedFile> subset = collected.getAnalyzed().stream()
                    .filter(item -> allowed.contains(item.getRef().getRelativePath().replace('\\', '/')))
                    .toList();
            int dropped = collected.getAnalyzed().size() - subset.size();
            collected = new ScanFileCollector.Collected(subset, collected.getSkipped(),
                    collected.isTruncated(), collected.getVisited());
            log.info("增量扫描 {}：{}，命中待扫 {}，跳过未变更 {}", run.getId(),
                    scope.summary(), subset.size(), dropped);
            runLogger.info(run.getId(), ScanRunStageRecorder.STAGE_PARSE,
                    "增量范围：%s；变更 %d 个文件，一跳扩散 %d 个，数据流关联 %d 个，最终待扫 %d 个",
                    scope.summary(), scope.getChanged().size(), scope.getExpanded().size(),
                    scope.getSymbols().isEmpty() ? 0 : subset.size() - scope.getChanged().size(),
                    subset.size());
        }
        stageRecorder.finish(stages, ScanRunStageRecorder.STAGE_PARSE,
                detail("analyzed", collected.getAnalyzed().size(), "skipped", collected.getSkipped().size(),
                        "visited", collected.getVisited(), "truncated", collected.isTruncated(),
                        "scope", scope == null ? "FULL" : scope.getMode(),
                        "changed", scope == null ? 0 : scope.getChanged().size(),
                        "expanded", scope == null ? 0 : scope.getExpanded().size()));
        run.setStage(ScanRunStageRecorder.STAGE_LANGUAGE);
        scanRunMapper.updateById(run);

        // 3 语言识别
        stageRecorder.start(stages, ScanRunStageRecorder.STAGE_LANGUAGE);
        Map<String, Long> languageStats = collected.getAnalyzed().stream()
                .collect(Collectors.groupingBy(item -> item.getRef().getLanguage(),
                        LinkedHashMap::new, Collectors.counting()));
        runLogger.info(run.getId(), ScanRunStageRecorder.STAGE_LANGUAGE,
                "语言识别完成：%s", languageStats.isEmpty() ? "无待分析文件" : languageStats.toString());
        stageRecorder.finish(stages, ScanRunStageRecorder.STAGE_LANGUAGE, JsonUtil.toJson(languageStats));
        run.setStage(ScanRunStageRecorder.STAGE_ENGINE);
        scanRunMapper.updateById(run);

        // 4 引擎检测
        stageRecorder.start(stages, ScanRunStageRecorder.STAGE_ENGINE);
        ScanRuleLoader.LoadedRules loadedRules = ruleLoader.load(run.getProjectId());
        run.setRuleSnapshotJson(loadedRules.getSnapshotJson());
        scanRunMapper.updateById(run);
        runLogger.info(run.getId(), ScanRunStageRecorder.STAGE_ENGINE,
                "规则加载完成：启用规则 %d 条（含污点规则），快照 %s",
                loadedRules.getRules().size(),
                run.getRuleSnapshotHash() == null ? "—"
                        : run.getRuleSnapshotHash().substring(0, Math.min(12, run.getRuleSnapshotHash().length())));
        long engineStart = System.currentTimeMillis();
        List<Finding> rawFindings = analyze(collected.getAnalyzed(), loadedRules, run);
        runLogger.info(run.getId(), ScanRunStageRecorder.STAGE_ENGINE,
                "引擎检测完成：原始命中 %d 条，耗时 %d ms", rawFindings.size(),
                System.currentTimeMillis() - engineStart);
        Map<String, Long> hitByRule = rawFindings.stream()
                .collect(Collectors.groupingBy(f -> f.getRuleId() == null ? "未知规则" : f.getRuleId(),
                        Collectors.counting()));
        hitByRule.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .limit(5)
                .forEach(entry -> runLogger.info(run.getId(), ScanRunStageRecorder.STAGE_ENGINE,
                        "命中规则 TOP：%s × %d", entry.getKey(), entry.getValue()));
        Map<String, Long> hitBySeverity = rawFindings.stream()
                .collect(Collectors.groupingBy(f -> f.getSeverity() == null ? "UNKNOWN" : f.getSeverity(),
                        LinkedHashMap::new, Collectors.counting()));
        runLogger.info(run.getId(), ScanRunStageRecorder.STAGE_ENGINE, "命中等级分布：%s", hitBySeverity);
        stageRecorder.finish(stages, ScanRunStageRecorder.STAGE_ENGINE,
                detail("ruleCount", loadedRules.getRules().size(), "rawFindings", rawFindings.size(),
                        "engine", BuiltinRegexEngine.ENGINE_CODE));
        run.setStage(ScanRunStageRecorder.STAGE_NORMALIZE);
        scanRunMapper.updateById(run);

        // 5 归一化、去重与落库
        stageRecorder.start(stages, ScanRunStageRecorder.STAGE_NORMALIZE);
        List<Finding> findings = normalizer.normalize(rawFindings);
        runLogger.info(run.getId(), ScanRunStageRecorder.STAGE_NORMALIZE,
                "结果归一化：原始 %d 条，去重后 %d 条", rawFindings.size(), findings.size());
        // 源码级忽略注释：规则库/样例/测试里的危险 API 字符串可按行标注忽略
        int beforeIgnore = findings.size();
        findings = ignoreCommentFilter.filter(findings, resolveWorkspace(run));
        if (beforeIgnore != findings.size()) {
            runLogger.info(run.getId(), ScanRunStageRecorder.STAGE_NORMALIZE,
                    "忽略注释过滤：丢弃 %d 条，保留 %d 条", beforeIgnore - findings.size(), findings.size());
        }
        Map<String, Long> perFile = findings.stream()
                .collect(Collectors.groupingBy(Finding::getFilePath, Collectors.counting()));
        IssueBatchWriter.WriteResult writeResult = issueBatchWriter.write(run, findings);
        int closedByDelete = 0;
        if (scope != null && !scope.getDeleted().isEmpty()) {
            closedByDelete = issueMapper.update(null, new LambdaUpdateWrapper<IssIssue>()
                    .eq(IssIssue::getProjectId, run.getProjectId())
                    .in(IssIssue::getFilePath, scope.getDeleted())
                    .in(IssIssue::getStatus, List.of(Enums.IssueStatus.OPEN.name(),
                            Enums.IssueStatus.FIXED.name(), Enums.IssueStatus.REOPENED.name()))
                    .set(IssIssue::getStatus, Enums.IssueStatus.CLOSED.name())
                    .set(IssIssue::getUpdatedAt, LocalDateTime.now()));
            if (closedByDelete > 0) {
                log.info("增量扫描 {}：文件已删除，关闭 {} 条历史问题", run.getId(), closedByDelete);
            }
        }
        List<ScanRunFile> fileRows = buildFileRows(run, collected, perFile);
        int fileRowsWritten = scanFileWriter.writeAll(fileRows);
        runLogger.info(run.getId(), ScanRunStageRecorder.STAGE_NORMALIZE,
                "问题落库：新增 %d 条，复现更新 %d 条，文件明细 %d 行，文件删除关闭 %d 条",
                writeResult.getCreated().size(), writeResult.getUpdated(), fileRowsWritten, closedByDelete);
        stageRecorder.finish(stages, ScanRunStageRecorder.STAGE_NORMALIZE,
                detail("normalized", findings.size(), "created", writeResult.getCreated().size(),
                        "reappeared", writeResult.getUpdated(), "fileRows", fileRowsWritten,
                        "closedByDelete", closedByDelete));
        run.setStage(ScanRunStageRecorder.STAGE_GATE);
        scanRunMapper.updateById(run);

        // 6 门禁判定（自动触发，失败不阻断扫描结论）
        stageRecorder.start(stages, ScanRunStageRecorder.STAGE_GATE);
        String gate = evaluateGate(run);
        if (gate == null) {
            runLogger.info(run.getId(), ScanRunStageRecorder.STAGE_GATE,
                    "未启用自动门禁，可手动调用 POST /gate/evaluate 判定");
            stageRecorder.skip(stages, ScanRunStageRecorder.STAGE_GATE,
                    "未启用自动门禁，可调用 POST /gate/evaluate 手动判定");
        } else {
            runLogger.info(run.getId(), ScanRunStageRecorder.STAGE_GATE, "门禁判定结果：%s", gate);
            stageRecorder.finish(stages, ScanRunStageRecorder.STAGE_GATE, detail("gateResult", gate));
        }
        run.setStage(ScanRunStageRecorder.STAGE_REPORT);
        scanRunMapper.updateById(run);

        // 7 报表生成（由 RPT 模块按需生成）
        stageRecorder.start(stages, ScanRunStageRecorder.STAGE_REPORT);
        stageRecorder.skip(stages, ScanRunStageRecorder.STAGE_REPORT, "报表由 RPT 模块按需生成");

        // 统计回写
        run.setFileTotal(collected.getAnalyzed().size() + collected.getSkipped().size());
        run.setFileScanned(collected.getAnalyzed().size());
        run.setIssueTotal(findings.size());
        int[] severitySnapshot = new int[5];
        for (Finding finding : findings) {
            String severity = finding.getSeverity() == null
                    ? "" : finding.getSeverity().toUpperCase(java.util.Locale.ROOT);
            // add by ydlixd 20261210 已核对：本 switch 已含 default 分支（其余等级归入 INFO 计数），无需补充（扫描误报）
            switch (severity) {
                case "CRITICAL" -> severitySnapshot[0]++;
                case "HIGH" -> severitySnapshot[1]++;
                case "MEDIUM" -> severitySnapshot[2]++;
                case "LOW" -> severitySnapshot[3]++;
                default -> severitySnapshot[4]++;
            }
        }
        run.setCriticalCnt(severitySnapshot[0]);
        run.setHighCnt(severitySnapshot[1]);
        run.setMediumCnt(severitySnapshot[2]);
        run.setLowCnt(severitySnapshot[3]);
        run.setInfoCnt(severitySnapshot[4]);
        run.setNewIssueTotal(writeResult.getCreated().size());
        workspaceCache.remove(run.getId());
        run.setStatus(Enums.RunStatus.SUCCESS.name());
        run.setStage(ScanRunStageRecorder.STAGE_REPORT);
        run.setFinishedAt(LocalDateTime.now());
        scanRunMapper.updateById(run);

        // 审计事件：AuditRecorder 存在时由状态机写入，否则直写 aud_result_event
        runLogger.info(run.getId(), ScanRunStageRecorder.STAGE_REPORT,
                "扫描完成：文件 %d（分析 %d / 跳过 %d），问题 %d（新增 %d），总耗时 %d ms",
                run.getFileTotal(), run.getFileScanned(),
                collected.getSkipped().size(), run.getIssueTotal(), run.getNewIssueTotal(),
                run.getStartedAt() == null ? 0
                        : java.time.Duration.between(run.getStartedAt(), run.getFinishedAt()).toMillis());
        runLogger.clear(run.getId());
        auditPublisher.publish(run, writeResult.getCreated());
        if (collected.isTruncated()) {
            log.warn("扫描 {} 文件数超过上限 {}，仅分析前 {} 个", run.getId(), maxFiles, maxFiles);
        }
        log.info("扫描 {} 完成：文件 {}，命中 {}，新增 {}，复现 {}", run.getId(),
                collected.getAnalyzed().size(), findings.size(), writeResult.getCreated().size(),
                writeResult.getUpdated());
        notifyScanFinished(run, task, findings, collected.getAnalyzed().size());
    }

    /**
     * 扫描完成推送站内信：标题体现任务，正文给出漏洞总数与高/中/低危分布。
     * 推送失败不影响扫描结果，仅记录告警。
     */
    private void notifyScanFinished(ScanRun run, ScanTask task, List<Finding> findings, int fileCount) {
        try {
            Long receiver = run.getCreatedBy() == null ? 0L : run.getCreatedBy();
            if (receiver <= 0L) {
                receiver = task == null || task.getCreatedBy() == null ? 0L : task.getCreatedBy();
            }
            if (receiver <= 0L) {
                return;
            }
            long critical = 0;
            long high = 0;
            long medium = 0;
            long low = 0;
            long infoCnt = 0;
            for (Finding finding : findings) {
                String severity = finding.getSeverity() == null
                        ? "" : finding.getSeverity().toUpperCase(java.util.Locale.ROOT);
                switch (severity) {
                    case "CRITICAL" -> critical++;
                    case "HIGH" -> high++;
                    case "MEDIUM" -> medium++;
                    case "LOW" -> low++;
                    default -> infoCnt++;
                }
            }
            String taskName = task == null || task.getName() == null ? "未命名任务" : task.getName();
            StringBuilder content = new StringBuilder();
            content.append("任务「").append(taskName).append("」(").append(run.getRunNo()).append(") 扫描完成：");
            content.append("共发现漏洞 ").append(findings.size()).append(" 个，");
            content.append("严重 ").append(critical).append(" 个、");
            content.append("高危 ").append(high).append(" 个、");
            content.append("中危 ").append(medium).append(" 个、");
            content.append("低危 ").append(low).append(" 个、");
            content.append("提示 ").append(infoCnt).append(" 个；");
            content.append("扫描文件 ").append(fileCount).append(" 个。");
            String severity = critical > 0 ? "CRITICAL" : high > 0 ? "HIGH" : medium > 0 ? "MEDIUM" : "LOW";
            notificationService.push(receiver, run.getProjectId(),
                    "扫描完成：" + taskName, content.toString(), "SCAN_DONE", run.getId(), severity);
        } catch (RuntimeException e) {
            log.warn("扫描 {} 完成通知推送失败：{}", run.getId(), e.getMessage());
        }
    }

    /** 按语言分组调用引擎适配器；Semgrep 一次进程覆盖所有语言，内置引擎补齐度量类规则。 */
    private List<Finding> analyze(List<ScanFileCollector.CollectedFile> files,
                                  ScanRuleLoader.LoadedRules loadedRules, ScanRun run) {
        if (files.isEmpty()) {
            return List.of();
        }
        List<String> languages = files.stream()
                .map(file -> file.getRef().getLanguage()).distinct().toList();
        Path workspace = resolveWorkspace(run);
        String workspacePath = workspace == null ? null : workspace.toString();
        List<Finding> findings = new ArrayList<>();

        // 1) Semgrep：一次进程扫描全部文件，避免"每个语言起一次、每次都遍历工作区"的重复开销
        EngineAdapter semgrep = semgrepAdapter(languages);
        boolean semgrepUsed = false;
        if (semgrep != null) {
            List<FileRef> all = files.stream().map(ScanFileCollector.CollectedFile::getRef).toList();
            ScanContext context = new ScanContext(run.getId(), run.getProjectId(), workspacePath,
                    all, loadedRules.getRules(), maxFileSizeKb, timeoutSeconds);
            long begin = System.currentTimeMillis();
            List<Finding> produced = semgrep.analyze(context);
            if (produced != null && !produced.isEmpty()) {
                findings.addAll(produced);
            }
            semgrepUsed = true;
            log.debug("引擎 semgrep 完成 {} 个文件，命中 {} 条，耗时 {} ms", all.size(),
                    produced == null ? 0 : produced.size(), System.currentTimeMillis() - begin);
        }

        // 2) 其余引擎按语言执行；Semgrep 已覆盖的语言只让内置引擎跑度量类规则
        Map<String, List<FileRef>> byLanguage = new LinkedHashMap<>();
        for (ScanFileCollector.CollectedFile file : files) {
            byLanguage.computeIfAbsent(file.getRef().getLanguage(), key -> new ArrayList<>())
                    .add(file.getRef());
        }
        for (Map.Entry<String, List<FileRef>> entry : byLanguage.entrySet()) {
            for (EngineAdapter adapter : resolveEngines(entry.getKey())) {
                if ("semgrep".equals(adapter.engineCode())) {
                    continue;
                }
                List<RuleSpec> adapterRules = loadedRules.getRules();
                if (semgrepUsed && semgrep.supports(entry.getKey())
                        && "builtin-regex".equals(adapter.engineCode())) {
                    adapterRules = adapterRules.stream().filter(ScanExecutor::isMetricRule).toList();
                    if (adapterRules.isEmpty()) {
                        continue;
                    }
                }
                ScanContext context = new ScanContext(run.getId(), run.getProjectId(),
                        workspacePath, entry.getValue(), adapterRules, maxFileSizeKb, timeoutSeconds);
                List<Finding> produced = adapter.analyze(context);
                if (produced != null && !produced.isEmpty()) {
                    findings.addAll(produced);
                }
                log.debug("引擎 {} 完成语言 {}，规则 {} 条，命中 {} 条", adapter.engineCode(),
                        entry.getKey(), adapterRules.size(), produced == null ? 0 : produced.size());
            }
        }
        return findings;
    }

    /** 选择可用的 Semgrep 适配器；runtime=builtin 或没有可支持语言时返回 null。 */
    private EngineAdapter semgrepAdapter(List<String> languages) {
        String mode = engineRuntime == null ? "auto" : engineRuntime.trim().toLowerCase();
        if ("builtin".equals(mode)) {
            return null;
        }
        return engineAdapters.stream()
                .filter(adapter -> "semgrep".equals(adapter.engineCode()))
                .filter(adapter -> languages.stream().anyMatch(adapter::supports))
                .findFirst()
                .orElse(null);
    }

    /** 判断规则是否为度量类（超长方法、关键字计数等），这类规则只能由内置引擎执行。 */
    private static boolean isMetricRule(RuleSpec rule) {
        String json = rule.getPatternJson();
        if (json == null || json.isBlank()) {
            return false;
        }
        try {
            com.fasterxml.jackson.databind.JsonNode node = JsonUtil.mapper().readTree(json);
            return node.isObject() && "metric".equalsIgnoreCase(node.path("type").asText(""));
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 选择支持目标语言的引擎集合。
     * runtime 取值：auto（优先 Semgrep，不可用回退内置）、semgrep、builtin、all（两者并行，结果去重）。
     */
    private List<EngineAdapter> resolveEngines(String language) {
        List<EngineAdapter> supporting = engineAdapters.stream()
                .filter(adapter -> adapter.supports(language))
                .toList();
        if (supporting.isEmpty()) {
            throw BizException.of(ErrorCodes.DET_ENGINE_UNAVAILABLE, "没有可用引擎支持语言：" + language);
        }
        String mode = engineRuntime == null ? "auto" : engineRuntime.trim().toLowerCase();
        List<EngineAdapter> chosen;
        switch (mode) {
            case "builtin":
                chosen = supporting.stream().filter(a -> "builtin-regex".equals(a.engineCode())).toList();
                break;
            case "semgrep":
                chosen = supporting.stream().filter(a -> "semgrep".equals(a.engineCode())).toList();
                break;
            case "all":
                chosen = supporting;
                break;
            default:
                chosen = supporting.stream().filter(a -> "semgrep".equals(a.engineCode())).toList();
                if (chosen.isEmpty()) {
                    chosen = supporting.stream().filter(a -> "builtin-regex".equals(a.engineCode())).toList();
                }
                break;
        }
        return chosen.isEmpty() ? List.of(supporting.get(0)) : chosen;
    }

    /**
     * 合并排除规则：任务自定义排除 + 全局默认排除（测试/样例/规则库数据）。
     * 任务显式配置了 pathExclude 时仍叠加默认排除，避免样例字符串被当作真实缺陷。
     */
    private String mergeExcludes(String taskExcludes) {
        if (defaultExcludes == null || defaultExcludes.isBlank()) {
            return taskExcludes;
        }
        if (taskExcludes == null || taskExcludes.isBlank()) {
            return defaultExcludes;
        }
        return defaultExcludes + "," + taskExcludes;
    }

    /** 定位扫描工作目录：仓库本地路径 → 工作区子目录 → 工作区根目录。 */
    /**
     * 定位可扫描目录：委托给工作区准备器。
     *
     * <p>本地目录直接使用；远程 Git 仓库克隆或更新到工作区；未关联仓库时抛出
     * 明确的业务错误，不再静默降级去扫描工作区根目录。</p>
     */
    private Path resolveWorkspace(ScanRun run) {
        // 一次执行内只准备一次：拉取阶段与后续解析共用同一目录，避免重复 clone
        return workspaceCache.computeIfAbsent(run.getId(), id -> repoWorkspacePreparer.prepare(run));
    }

    /** 判断是否远程 Git 地址。 */
    private boolean isRemoteUrl(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://")
                || lower.startsWith("ssh://") || lower.startsWith("git://") || lower.startsWith("git@");
    }

    /** 安全解析路径，非法路径返回 null。 */
    private Path safePath(String value) {
        try {
            return Paths.get(value);
        } catch (InvalidPathException e) {
            return null;
        }
    }

    /** 构造 scan_run_file 明细，包含已分析与跳过文件。 */
    private List<ScanRunFile> buildFileRows(ScanRun run, ScanFileCollector.Collected collected,
                                            Map<String, Long> perFile) {
        List<ScanRunFile> rows = new ArrayList<>();
        for (ScanFileCollector.CollectedFile file : collected.getAnalyzed()) {
            ScanRunFile row = new ScanRunFile();
            row.setId(IdGen.nextId());
            row.setRunId(run.getId());
            row.setFilePath(file.getRef().getRelativePath());
            row.setFileHash(file.getFileHash() == null ? "" : file.getFileHash());
            row.setLanguage(file.getRef().getLanguage());
            row.setLineTotal(file.getLineTotal());
            row.setLineAnalyzed(file.getLineTotal());
            Long count = perFile.get(file.getRef().getRelativePath());
            row.setIssueCount(count == null ? 0 : count.intValue());
            row.setEngineCode(BuiltinRegexEngine.ENGINE_CODE);
            row.setStatus("OK");
            row.setCostMs(0);
            rows.add(row);
        }
        for (ScanFileCollector.CollectedFile file : collected.getSkipped()) {
            ScanRunFile row = new ScanRunFile();
            row.setId(IdGen.nextId());
            row.setRunId(run.getId());
            row.setFilePath(file.getRef().getRelativePath());
            row.setFileHash("");
            row.setLanguage(file.getRef().getLanguage());
            row.setLineTotal(0);
            row.setLineAnalyzed(0);
            row.setIssueCount(0);
            row.setEngineCode(BuiltinRegexEngine.ENGINE_CODE);
            row.setStatus("SKIPPED");
            row.setCostMs(0);
            row.setSkipReason(file.getSkipReason());
            rows.add(row);
        }
        return rows;
    }

    /** 自动门禁判定，返回结论；未安装门禁服务或判定异常时返回 null。 */
    private String evaluateGate(ScanRun run) {
        GateService gateService = gateServiceProvider.getIfAvailable();
        if (gateService == null) {
            return null;
        }
        try {
            return gateService.evaluateRun(run.getId());
        } catch (RuntimeException e) {
            log.warn("扫描 {} 自动门禁判定失败：{}", run.getId(), e.getMessage());
            return null;
        }
    }

    /** 统一失败处理：写当前阶段失败、后续阶段跳过、更新执行记录失败状态。 */
    private void fail(ScanRun run, Map<String, ScanRunStage> stages, Enums.RunStatus status,
                      String stageCode, String code, String message) {
        String error = code + " " + (message == null ? "" : message);
        stageRecorder.fail(stages, stageCode, error);
        stageRecorder.skipAfter(stages, stageCode, "前置阶段失败，跳过");
        run.setStatus(status.name());
        run.setStage(stageCode);
        run.setFinishedAt(LocalDateTime.now());
        run.setFailReason(error.length() > 500 ? error.substring(0, 500) : error);
        scanRunMapper.updateById(run);
    }

    /**
     * 手动重试：重置为 QUEUED 后重新发布扫描请求事件，异步执行。
     */
    @Transactional(rollbackFor = Exception.class)
    public void retry(Long runId) {
        ScanRun run = scanRunMapper.selectById(runId);
        if (run == null) {
            throw BizException.notFound("扫描执行记录");
        }
        Set<String> retryable = Set.of(Enums.RunStatus.FAILED.name(), Enums.RunStatus.TIMEOUT.name(),
                Enums.RunStatus.CANCELED.name(), Enums.RunStatus.QUEUED.name());
        if (!retryable.contains(run.getStatus())) {
            throw BizException.invalid("当前状态不可重试：" + run.getStatus());
        }
        scanRunMapper.update(null, new LambdaUpdateWrapper<ScanRun>()
                .eq(ScanRun::getId, runId)
                .set(ScanRun::getStatus, Enums.RunStatus.QUEUED.name())
                .set(ScanRun::getStage, ScanRunStageRecorder.STAGE_PULL)
                .set(ScanRun::getFailReason, null)
                .set(ScanRun::getStartedAt, null)
                .set(ScanRun::getFinishedAt, null)
                .set(ScanRun::getIssueTotal, 0)
                .set(ScanRun::getNewIssueTotal, 0));
        stageRecorder.clear(runId);
        eventPublisher.publishEvent(new ScanRequestedEvent(runId, run.getProjectId(), run.getRepoId()));
    }

    /** 构造阶段明细 JSON。 */
    private String detail(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put(String.valueOf(pairs[i]), pairs[i + 1]);
        }
        return JsonUtil.toJson(map);
    }
}

