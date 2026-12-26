package com.codesentry.service.gate;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codesentry.common.api.PageResult;
import com.codesentry.common.enums.Enums;
import com.codesentry.common.error.BizException;
import com.codesentry.common.util.IdGen;
import com.codesentry.common.util.JsonUtil;
import com.codesentry.dao.entity.GateConfig;
import com.codesentry.dao.entity.GateResult;
import com.codesentry.dao.entity.IssIssue;
import com.codesentry.dao.entity.ScanRun;
import com.codesentry.dao.entity.SysConfig;
import com.codesentry.dao.mapper.GateConfigMapper;
import com.codesentry.dao.mapper.GateResultMapper;
import com.codesentry.dao.mapper.IssIssueMapper;
import com.codesentry.dao.mapper.ScanRunMapper;
import com.codesentry.dao.mapper.SysConfigMapper;
import com.codesentry.service.contract.ContractTypes;
import com.codesentry.service.iss.IssueStateMachine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 门禁服务：维护门禁阈值配置，按执行记录统计候选集并给出 PASS/BLOCK/WARN/NOT_READY 结论。
 * <p>候选集排除 WAIVED / FALSE_POSITIVE / CLOSED 与白名单抑制问题，黑名单问题强制计入；
 * 判定结果写入 gate_result 并回写 scan_run.gate_result。</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class GateService {

    /** 全局默认失败策略。 */
    private static final String DEFAULT_FAIL_STRATEGY = "BLOCK";

    /** 系统配置中失败策略的键前缀。 */
    private static final String FAIL_STRATEGY_KEY_PREFIX = "gate.failStrategy.";

    /** 阻断项明细上限。 */
    private static final int MAX_VIOLATIONS = 200;

    private final GateConfigMapper gateConfigMapper;
    private final GateResultMapper gateResultMapper;
    private final ScanRunMapper scanRunMapper;
    private final IssIssueMapper issueMapper;
    private final SysConfigMapper sysConfigMapper;

    /** 结果级名单匹配器可选注入：res 模块未就绪时按无名单处理。 */
    private final ObjectProvider<ContractTypes.ExclusionMatcher> exclusionMatcherProvider;

    /** 门禁配置缓存：判定是高频接口，配置查询每请求 1~3 次，缓存 30 秒。 */
    private final java.util.Map<Long, CachedConfig> configCache = new java.util.concurrent.ConcurrentHashMap<>();

    /** 失败策略缓存（sys_config 读取较慢）。 */
    private final java.util.Map<Long, CachedStrategy> strategyCache = new java.util.concurrent.ConcurrentHashMap<>();

    /** 缓存有效期。 */
    private static final long CACHE_TTL_MS = 30_000L;

    /** 查询项目门禁配置，不存在时返回默认值视图。 */
    public GateConfigView config(Long projectId) {
        GateConfig config = resolveConfig(projectId);
        GateConfigView view = new GateConfigView();
        view.setConfig(config);
        configCache.remove(projectId == null ? -1L : projectId);
        view.setFailStrategy(resolveFailStrategy(projectId));
        return view;
    }

    /** 保存项目门禁配置，失败策略一并写入系统配置。 */
    @Transactional(rollbackFor = Exception.class)
    public GateConfigView saveConfig(GateConfigCommand command) {
        if (command == null) {
            throw BizException.invalid("门禁配置不能为空");
        }
        Long projectId = command.getProjectId();
        GateConfig config = findProjectConfig(projectId);
        boolean create = config == null;
        if (create) {
            config = new GateConfig();
            config.setId(IdGen.nextId());
            config.setProjectId(projectId);
            config.setName(command.getName() == null || command.getName().isBlank() ? "门禁配置" : command.getName());
            config.setBlockCritical(1);
            config.setBlockHigh(1);
            config.setEnableHighWarn(0);
            config.setWarnMedium(1);
            config.setBaselineIgnore(1);
            config.setTimeoutSeconds(300);
            config.setMaxNewCritical(0);
            config.setMaxNewHigh(0);
            config.setIsDefault(projectId == null ? 1 : 0);
        }
        if (command.getName() != null && !command.getName().isBlank()) {
            config.setName(command.getName().trim());
        }
        if (command.getMaxCritical() != null) {
            config.setMaxNewCritical(Math.max(0, command.getMaxCritical()));
        }
        if (command.getMaxHigh() != null) {
            config.setMaxNewHigh(Math.max(0, command.getMaxHigh()));
        }
        if (command.getBlockCritical() != null) {
            config.setBlockCritical(command.getBlockCritical() > 0 ? 1 : 0);
        }
        if (command.getBlockHigh() != null) {
            config.setBlockHigh(command.getBlockHigh() > 0 ? 1 : 0);
        }
        if (command.getEnableHighWarn() != null) {
            config.setEnableHighWarn(command.getEnableHighWarn() > 0 ? 1 : 0);
        }
        if (command.getWarnMedium() != null) {
            config.setWarnMedium(command.getWarnMedium() > 0 ? 1 : 0);
        }
        if (command.getBaselineIgnore() != null) {
            config.setBaselineIgnore(command.getBaselineIgnore() > 0 ? 1 : 0);
        }
        if (command.getTimeoutSeconds() != null) {
            config.setTimeoutSeconds(Math.max(30, command.getTimeoutSeconds()));
        }
        if (create) {
            gateConfigMapper.insert(config);
        } else {
            gateConfigMapper.updateById(config);
        }
        // 配置变更后立即失效缓存，避免判定读到旧阈值
        configCache.remove(projectId == null ? -1L : projectId);
        configCache.remove(-1L);
        String failStrategy = normalizeFailStrategy(command.getFailStrategy());
        saveFailStrategy(projectId, failStrategy);
        return config(projectId);
    }

    /**
     * 执行门禁判定：定位扫描 → 统计候选集 → 应用阈值 → 写 gate_result → 回写 scan_run。
     */
    @Transactional(rollbackFor = Exception.class)
    public GateEvaluation evaluate(GateEvaluateCommand command) { // codesentry:ignore CS-JAVA-METRIC-015 —— 门禁判定主流程，步骤线性且顺序敏感，拆分反而降低可读性
        long started = System.currentTimeMillis();
        GateEvaluateCommand request = command == null ? new GateEvaluateCommand() : command;
        ScanRun run = resolveRun(request);
        Long projectId = request.getProjectId() != null
                ? request.getProjectId()
                : (run == null ? null : run.getProjectId());
        GateConfig config = resolveConfig(projectId);
        String failStrategy = resolveFailStrategy(projectId);

        if (run == null) {
            GateEvaluation notReady = new GateEvaluation();
            notReady.setResult(Enums.GateResult.NOT_READY.name());
            notReady.setReason("未找到可判定的扫描执行记录");
            log.info("门禁判定未就绪：projectId={} branch={} commitId={}", projectId,
                    request.getBranch(), request.getCommitId());
            return notReady;
        }
        Long runProjectId = run.getProjectId() == null ? projectId : run.getProjectId();
        if (!Enums.RunStatus.SUCCESS.name().equals(run.getStatus())) {
            GateResult entity = persist(run, runProjectId, config, Enums.GateResult.NOT_READY.name(),
                    0, 0, 0, 0, 0, 0, 0, "扫描状态为 " + run.getStatus() + "，尚不可判定",
                    failStrategy, List.of(), false, started);
            return buildEvaluation(entity, "扫描未成功完成，当前状态：" + run.getStatus(),
                    List.of(), 0, 0, 0, 0, 0, false);
        }

        // 只取判定所需列：code_snippet 等 TEXT 字段不参与门禁，取全行会让大项目判定放大数倍
        List<IssIssue> issues = issueMapper.selectList(new LambdaQueryWrapper<IssIssue>()
                .select(IssIssue::getId, IssIssue::getProjectId, IssIssue::getRunId, IssIssue::getLastRunId,
                        IssIssue::getRuleId, IssIssue::getRuleName, IssIssue::getSeverity,
                        IssIssue::getFilePath, IssIssue::getLineStart, IssIssue::getStatus,
                        IssIssue::getIsBaseline, IssIssue::getWaiverId, IssIssue::getFingerprint)
                .and(w -> w.eq(IssIssue::getRunId, run.getId()).or().eq(IssIssue::getLastRunId, run.getId())));

        int critical = 0;
        int high = 0;
        int medium = 0;
        int low = 0;
        int newCnt = 0;
        int waived = 0;
        boolean blackForced = false;
        List<GateViolation> violations = new ArrayList<>();

        for (IssIssue issue : issues) {
            ContractTypes.ExclusionVerdict verdict = verdictOf(issue);
            boolean black = verdict == ContractTypes.ExclusionVerdict.BLACK;
            if (black) {
                blackForced = true;
            } else {
                if (IssueStateMachine.isFinalStatus(issue.getStatus())) {
                    waived++;
                    continue;
                }
                if (verdict == ContractTypes.ExclusionVerdict.WHITE) {
                    waived++;
                    continue;
                }
                if (config.getBaselineIgnore() != null && config.getBaselineIgnore() == 1
                        && issue.getIsBaseline() != null && issue.getIsBaseline() == 1) {
                    continue;
                }
            }
            String severity = issue.getSeverity() == null ? "" : issue.getSeverity().toUpperCase(Locale.ROOT);
            // add by ydlixd 20261210 已核对：本 switch 已含 default 分支（INFO 级不参与阻断统计），无需补充（扫描误报）
            switch (severity) {
                case "CRITICAL" -> critical++;
                case "HIGH" -> high++;
                case "MEDIUM" -> medium++;
                case "LOW" -> low++;
                default -> {
                    // INFO 级不参与阻断统计
                }
            }
            if (issue.getIsBaseline() == null || issue.getIsBaseline() == 0) {
                newCnt++;
            }
            if (("CRITICAL".equals(severity) || "HIGH".equals(severity) || "MEDIUM".equals(severity))
                    && violations.size() < MAX_VIOLATIONS) {
                violations.add(toViolation(issue, severity));
            }
        }

        int maxCritical = config.getMaxNewCritical() == null ? 0 : config.getMaxNewCritical();
        int maxHigh = config.getMaxNewHigh() == null ? 0 : config.getMaxNewHigh();
        boolean blockCritical = config.getBlockCritical() != null && config.getBlockCritical() == 1;
        boolean blockHigh = config.getBlockHigh() != null && config.getBlockHigh() == 1;
        boolean highWarn = config.getEnableHighWarn() != null && config.getEnableHighWarn() == 1;
        boolean warnMedium = config.getWarnMedium() != null && config.getWarnMedium() == 1;

        String result;
        String reason;
        if (blockCritical && critical > 0) {
            result = Enums.GateResult.BLOCK.name();
            reason = "严重级问题 " + critical + " 个，触发阻断";
        } else if (critical > maxCritical) {
            result = failStrategy;
            reason = "新增严重级问题 " + critical + " 个，超过阈值 " + maxCritical;
        } else if (blockHigh && high > 0 && highWarn) {
            result = Enums.GateResult.WARN.name();
            reason = "高危问题 " + high + " 个，按配置降级为告警";
        } else if (blockHigh && high > 0) {
            result = Enums.GateResult.BLOCK.name();
            reason = "高危问题 " + high + " 个，触发阻断";
        } else if (high > maxHigh) {
            result = failStrategy;
            reason = "新增高危问题 " + high + " 个，超过阈值 " + maxHigh;
        } else if (warnMedium && medium > 0) {
            result = Enums.GateResult.WARN.name();
            reason = "中危问题 " + medium + " 个，输出告警";
        } else {
            result = Enums.GateResult.PASS.name();
            reason = "阈值内，判定通过";
        }

        GateResult entity = persist(run, runProjectId, config, result, critical, high, medium, low,
                newCnt, waived, (int) (System.currentTimeMillis() - started), reason, failStrategy,
                violations, blackForced, started);
        log.info("门禁判定完成：runId={} 结论={} critical={} high={} medium={}", run.getId(), result,
                critical, high, medium);
        return buildEvaluation(entity, reason, violations, critical, high, medium, low, waived, blackForced);
    }

    /** 自动门禁：扫描成功后按执行记录判定并返回结论，异常由调用方兜底。 */
    @Transactional(rollbackFor = Exception.class)
    public String evaluateRun(Long runId) {
        GateEvaluateCommand command = new GateEvaluateCommand();
        command.setRunId(runId);
        GateEvaluation evaluation = evaluate(command);
        return evaluation.getResult();
    }

    /** 分页查询门禁判定历史。 */
    public PageResult<GateResult> results(Long projectId, Long runId, String result, int page, int size) {
        LambdaQueryWrapper<GateResult> wrapper = new LambdaQueryWrapper<GateResult>()
                .eq(projectId != null, GateResult::getProjectId, projectId)
                .eq(runId != null, GateResult::getRunId, runId)
                .eq(result != null && !result.isBlank(), GateResult::getResult,
                        result == null ? null : result.trim().toUpperCase(Locale.ROOT))
                .orderByDesc(GateResult::getCreatedAt);
        Page<GateResult> paged = gateResultMapper.selectPage(new Page<>(Math.max(page, 1), clampSize(size)), wrapper);
        return PageResult.of(paged.getTotal(), (int) paged.getCurrent(), (int) paged.getSize(),
                paged.getRecords());
    }

    /** 落库门禁结论并回写执行记录。 */
    private GateResult persist(ScanRun run, Long projectId, GateConfig config, String result,
                               int critical, int high, int medium, int low, int newCnt, int waived,
                               int durationMs, String reason, String failStrategy,
                               List<GateViolation> violations, boolean blackForced, long started) {
        GateResult entity = new GateResult();
        entity.setId(IdGen.nextId());
        entity.setRunId(run.getId());
        entity.setProjectId(projectId == null ? 0L : projectId);
        entity.setGateConfigId(config.getId() == null ? 0L : config.getId());
        entity.setResult(result);
        entity.setCriticalCnt(critical);
        entity.setHighCnt(high);
        entity.setMediumCnt(medium);
        entity.setLowCnt(low);
        entity.setNewCnt(newCnt);
        entity.setWaivedCnt(waived);
        entity.setDurationMs(Math.max(0, (int) (System.currentTimeMillis() - started)));
        entity.setDetailJson(JsonUtil.toJson(buildDetail(run, failStrategy, reason, violations, blackForced)));

        // 同一执行记录的重复判定按"覆盖"处理：gate_result 对 (run_id, created_at) 有唯一约束，
        // 并发重复判定同一 run 时直接 insert 会撞唯一键（I7 压测发现），故先查后改。
        GateResult existing = gateResultMapper.selectOne(new LambdaQueryWrapper<GateResult>()
                .eq(GateResult::getRunId, run.getId())
                .orderByDesc(GateResult::getCreatedAt)
                .last("limit 1"));
        if (existing != null) {
            entity.setId(existing.getId());
            entity.setCreatedAt(existing.getCreatedAt());
            gateResultMapper.updateById(entity);
        } else {
            gateResultMapper.insert(entity);
        }

        run.setGateResult(result);
        scanRunMapper.updateById(run);
        return entity;
    }

    /** 构造判定明细 JSON。 */
    private Map<String, Object> buildDetail(ScanRun run, String failStrategy, String reason,
                                            List<GateViolation> violations, boolean blackForced) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("evaluatedAt", LocalDateTime.now().toString());
        detail.put("runNo", run.getRunNo());
        detail.put("branch", run.getBranch());
        detail.put("headCommit", run.getHeadCommit());
        detail.put("failStrategy", failStrategy);
        detail.put("reason", reason);
        detail.put("blackForced", blackForced);
        List<Map<String, Object>> items = new ArrayList<>();
        for (GateViolation violation : violations) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("issueId", violation.getIssueId());
            item.put("issueNo", violation.getIssueNo());
            item.put("ruleId", violation.getRuleId());
            item.put("severity", violation.getSeverity());
            item.put("filePath", violation.getFilePath());
            item.put("lineStart", violation.getLineStart());
            item.put("reason", violation.getReason());
            items.add(item);
        }
        detail.put("blocking", items);
        return detail;
    }

    /** 组装返回对象。 */
    private GateEvaluation buildEvaluation(GateResult entity, String reason, List<GateViolation> violations,
                                           int critical, int high, int medium, int low, int waived,
                                           boolean blackForced) {
        GateEvaluation evaluation = new GateEvaluation();
        evaluation.setResult(entity.getResult());
        evaluation.setReason(reason);
        evaluation.setGateResult(entity);
        evaluation.setBlocking(new ArrayList<>(violations));
        evaluation.setCriticalCount(critical);
        evaluation.setHighCount(high);
        evaluation.setMediumCount(medium);
        evaluation.setLowCount(low);
        evaluation.setWaivedCount(waived);
        evaluation.setBlackForced(blackForced);
        return evaluation;
    }

    /** 构造阻断项。 */
    private GateViolation toViolation(IssIssue issue, String severity) {
        GateViolation violation = new GateViolation();
        violation.setIssueId(issue.getId());
        violation.setIssueNo(issue.getIssueNo());
        violation.setRuleId(issue.getRuleId());
        violation.setRuleName(issue.getRuleName());
        violation.setSeverity(severity);
        violation.setFilePath(issue.getFilePath());
        violation.setLineStart(issue.getLineStart());
        violation.setReason(switch (severity) {
            case "CRITICAL" -> "严重级问题，触发阻断";
            case "HIGH" -> "高危问题，触发阻断或告警";
            default -> "中危问题，输出告警";
        });
        return violation;
    }

    /** 定位待判定的执行记录：优先 runId，其次分支 + 提交号。 */
    private ScanRun resolveRun(GateEvaluateCommand command) {
        if (command.getRunId() != null) {
            return scanRunMapper.selectById(command.getRunId());
        }
        if (command.getProjectId() == null) {
            return null;
        }
        LambdaQueryWrapper<ScanRun> wrapper = new LambdaQueryWrapper<ScanRun>()
                .eq(ScanRun::getProjectId, command.getProjectId());
        if (command.getBranch() != null && !command.getBranch().isBlank()) {
            wrapper.eq(ScanRun::getBranch, command.getBranch().trim());
        }
        if (command.getCommitId() != null && !command.getCommitId().isBlank()) {
            wrapper.eq(ScanRun::getHeadCommit, command.getCommitId().trim());
        }
        wrapper.orderByDesc(ScanRun::getCreatedAt);
        Page<ScanRun> page = new Page<>(1, 1);
        page.setSearchCount(false);
        List<ScanRun> records = scanRunMapper.selectPage(page, wrapper).getRecords();
        return records.isEmpty() ? null : records.get(0);
    }

    /** 解析门禁配置：项目配置 → 全局默认 → 内存默认。 */
    private GateConfig resolveConfig(Long projectId) {
        long key = projectId == null ? -1L : projectId;
        long nowMs = System.currentTimeMillis();
        CachedConfig cached = configCache.get(key);
        if (cached != null && nowMs - cached.loadedAt < CACHE_TTL_MS) {
            return cached.config;
        }
        GateConfig resolved = loadConfig(projectId);
        configCache.put(key, new CachedConfig(resolved, nowMs));
        return resolved;
    }

    /** 实际读取配置：项目配置 → 默认配置 → 内置默认。 */
    private GateConfig loadConfig(Long projectId) {
        GateConfig config = findProjectConfig(projectId);
        if (config != null) {
            return config;
        }
        List<GateConfig> defaults = gateConfigMapper.selectList(new LambdaQueryWrapper<GateConfig>()
                .isNull(GateConfig::getProjectId)
                .eq(GateConfig::getIsDefault, 1)
                .orderByDesc(GateConfig::getCreatedAt));
        if (!defaults.isEmpty()) {
            return defaults.get(0);
        }
        return defaultConfig();
    }

    /** 查询项目自身配置。 */
    private GateConfig findProjectConfig(Long projectId) {
        LambdaQueryWrapper<GateConfig> wrapper = new LambdaQueryWrapper<>();
        if (projectId == null) {
            wrapper.isNull(GateConfig::getProjectId);
        } else {
            wrapper.eq(GateConfig::getProjectId, projectId);
        }
        wrapper.orderByDesc(GateConfig::getCreatedAt);
        List<GateConfig> list = gateConfigMapper.selectList(wrapper);
        return list.isEmpty() ? null : list.get(0);
    }

    /** 未配置时使用内存默认值，不落库。 */
    private GateConfig defaultConfig() {
        GateConfig config = new GateConfig();
        config.setName("默认门禁配置");
        config.setBlockCritical(1);
        config.setBlockHigh(1);
        config.setEnableHighWarn(0);
        config.setWarnMedium(1);
        config.setBaselineIgnore(1);
        config.setTimeoutSeconds(300);
        config.setMaxNewCritical(0);
        config.setMaxNewHigh(0);
        config.setIsDefault(0);
        return config;
    }

    /** 读取失败策略，缺省 BLOCK。 */
    private String resolveFailStrategy(Long projectId) {
        long cacheKey = projectId == null ? -1L : projectId;
        long nowMs = System.currentTimeMillis();
        CachedStrategy cached = strategyCache.get(cacheKey);
        if (cached != null && nowMs - cached.loadedAt < CACHE_TTL_MS) {
            return cached.strategy;
        }
        String strategy = loadFailStrategy(projectId);
        strategyCache.put(cacheKey, new CachedStrategy(strategy, nowMs));
        return strategy;
    }

    /** 实际读取失败策略：sys_config 中无配置时取默认 BLOCK。 */
    private String loadFailStrategy(Long projectId) {
        String key = failStrategyKey(projectId);
        List<SysConfig> list = sysConfigMapper.selectList(new LambdaQueryWrapper<SysConfig>()
                .eq(SysConfig::getConfigKey, key));
        if (list.isEmpty() || list.get(0).getConfigValue() == null) {
            return DEFAULT_FAIL_STRATEGY;
        }
        String value = list.get(0).getConfigValue().trim();
        return "WARN".equalsIgnoreCase(value) ? "WARN" : "BLOCK";
    }

    /** 保存失败策略到系统配置。 */
    private void saveFailStrategy(Long projectId, String value) {
        strategyCache.remove(projectId == null ? -1L : projectId);
        String key = failStrategyKey(projectId);
        List<SysConfig> list = sysConfigMapper.selectList(new LambdaQueryWrapper<SysConfig>()
                .eq(SysConfig::getConfigKey, key));
        if (list.isEmpty()) {
            SysConfig config = new SysConfig();
            config.setId(IdGen.nextId());
            config.setConfigKey(key);
            config.setConfigValue(value);
            config.setValueType("STRING");
            config.setConfigGroup("GATE");
            config.setDescription("门禁超阈值失败策略：BLOCK / WARN");
            config.setBuiltin(0);
            config.setEditable(1);
            sysConfigMapper.insert(config);
        } else {
            SysConfig config = list.get(0);
            config.setConfigValue(value);
            sysConfigMapper.updateById(config);
        }
    }

    /** 失败策略配置键。 */
    private String failStrategyKey(Long projectId) {
        return FAIL_STRATEGY_KEY_PREFIX + (projectId == null ? "default" : projectId);
    }

    /** 失败策略归一化。 */
    private String normalizeFailStrategy(String value) {
        if (value == null || value.isBlank()) {
            return DEFAULT_FAIL_STRATEGY;
        }
        return "WARN".equalsIgnoreCase(value.trim()) ? "WARN" : "BLOCK";
    }

    /** 查询名单判定，未安装或异常时按无名单处理。 */
    /** 配置缓存项。 */
    private record CachedConfig(GateConfig config, long loadedAt) {
    }

    /** 失败策略缓存项。 */
    private record CachedStrategy(String strategy, long loadedAt) {
    }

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
            log.warn("门禁名单匹配失败，问题 {} 按无名单计入：{}", issue.getId(), e.getMessage());
            return ContractTypes.ExclusionVerdict.NONE;
        }
    }

    /** 每页条数兜底。 */
    private int clampSize(int size) {
        if (size < 1) {
            return 20;
        }
        return Math.min(size, 200);
    }
}
