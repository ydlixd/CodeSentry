package com.codesentry.service.sch;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codesentry.common.api.PageQuery;
import com.codesentry.common.api.PageResult;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.util.IdGen;
import com.codesentry.dao.entity.RepoRepository;
import com.codesentry.dao.entity.ScanRun;
import com.codesentry.dao.entity.ScanTask;
import com.codesentry.dao.entity.SysProject;
import com.codesentry.dao.mapper.RepoRepositoryMapper;
import com.codesentry.dao.mapper.ScanRunMapper;
import com.codesentry.dao.mapper.ScanTaskMapper;
import com.codesentry.dao.mapper.SysProjectMapper;
import com.codesentry.service.iam.ProjectGuard;
import com.codesentry.service.iam.support.AuditLogWriter;
import com.codesentry.service.iam.support.Pages;
import com.codesentry.service.sch.support.SerialNoService;
import com.codesentry.service.sch.view.TaskView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 扫描任务服务：任务定义增删改查，任务只描述「扫什么」，具体执行由 {@link RunService} 负责。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TaskService {

    /** 支持的扫描范围。 */
    private static final Set<String> SCAN_SCOPES = Set.of("INCREMENTAL", "FULL");

    /** 支持的触发方式。 */
    private static final Set<String> TRIGGER_TYPES = Set.of("MANUAL", "COMMIT", "SCHEDULE", "PIPELINE");

    /** 默认超时时间（秒）。 */
    private static final int DEFAULT_TIMEOUT_SECONDS = 3600;

    /** 默认优先级。 */
    private static final int DEFAULT_PRIORITY = 5;

    private final ScanTaskMapper taskMapper;
    private final ScanRunMapper runMapper;
    private final RepoRepositoryMapper repoMapper;
    private final SysProjectMapper projectMapper;
    private final ProjectGuard projectGuard;
    private final SerialNoService serialNoService;
    private final AuditLogWriter auditLogWriter;

    /**
     * 分页查询任务，支持 projectId/repoId/status 过滤。
     *
     * @param query     分页参数（keyword 匹配任务名、编号、分支）
     * @param projectId 项目 ID，为空时按数据范围过滤
     * @param repoId    仓库 ID，可空
     * @param status    启用状态，支持 1/0 与 ENABLED/DISABLED
     */
    public PageResult<TaskView> list(PageQuery query, Long projectId, Long repoId, String status) {
        Page<ScanTask> page = Pages.of(query);
        LambdaQueryWrapper<ScanTask> wrapper = new LambdaQueryWrapper<>();
        if (projectId != null) {
            projectGuard.check(projectId);
            wrapper.eq(ScanTask::getProjectId, projectId);
        } else {
            Set<Long> allowed = projectGuard.accessibleProjectIds();
            if (allowed != null) {
                if (allowed.isEmpty()) {
                    return Pages.empty(query);
                }
                wrapper.in(ScanTask::getProjectId, allowed);
            }
        }
        if (repoId != null) {
            wrapper.eq(ScanTask::getRepoId, repoId);
        }
        Integer enabled = parseEnabled(status);
        if (enabled != null) {
            wrapper.eq(ScanTask::getEnabled, enabled);
        }
        String keyword = query == null ? null : query.getKeyword();
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(ScanTask::getName, kw).or().like(ScanTask::getTaskNo, kw)
                    .or().like(ScanTask::getBranch, kw));
        }
        wrapper.orderByDesc(ScanTask::getCreatedAt);
        taskMapper.selectPage(page, wrapper);
        Map<Long, String> projectNames = projectNames(page.getRecords());
        Map<Long, String> repoNames = repoNames(page.getRecords());
        return Pages.toResult(page, task -> TaskView.of(task, projectNames.get(task.getProjectId()),
                repoNames.get(task.getRepoId())));
    }

    /**
     * 读取任务详情。
     */
    public TaskView get(Long id) {
        ScanTask task = requireTask(id);
        projectGuard.check(task.getProjectId());
        SysProject project = projectMapper.selectById(task.getProjectId());
        RepoRepository repo = task.getRepoId() == null ? null : repoMapper.selectById(task.getRepoId());
        return TaskView.of(task, project == null ? null : project.getName(),
                repo == null ? null : repo.getName());
    }

    /**
     * 新建扫描任务：校验项目权限、仓库归属与枚举取值，自动生成任务编号。
     */
    @Transactional(rollbackFor = Exception.class)
    public TaskView create(ScanTask entity) {
        if (entity.getProjectId() == null) {
            throw BizException.invalid("项目 ID 不能为空");
        }
        projectGuard.check(entity.getProjectId());
        SysProject project = projectMapper.selectById(entity.getProjectId());
        if (project == null) {
            throw new BizException(ErrorCodes.SYS_NOT_FOUND, "项目不存在");
        }
        RepoRepository repo = requireRepoOfProject(entity.getRepoId(), entity.getProjectId());
        if (entity.getName() == null || entity.getName().isBlank()) {
            throw BizException.invalid("任务名称不能为空");
        }
        String branch = entity.getBranch() == null || entity.getBranch().isBlank()
                ? repo.getDefaultBranch() : entity.getBranch().trim();
        validateScope(entity.getScanScope());
        validateTrigger(entity.getTriggerType(), entity.getCronExpr());

        entity.setId(IdGen.nextId());
        entity.setTaskNo(serialNoService.nextTaskNo());
        entity.setName(entity.getName().trim());
        entity.setBranch(branch);
        entity.setScanScope(entity.getScanScope() == null ? "INCREMENTAL" : entity.getScanScope().toUpperCase());
        entity.setTriggerType(entity.getTriggerType() == null ? "MANUAL" : entity.getTriggerType().toUpperCase());
        entity.setTimeoutSeconds(entity.getTimeoutSeconds() == null ? DEFAULT_TIMEOUT_SECONDS
                : entity.getTimeoutSeconds());
        entity.setPriority(entity.getPriority() == null ? DEFAULT_PRIORITY : entity.getPriority());
        entity.setEnabled(entity.getEnabled() == null ? 1 : entity.getEnabled());
        taskMapper.insert(entity);
        auditLogWriter.record("SCH", "TASK_CREATE", "SCAN_TASK", String.valueOf(entity.getId()), "SUCCESS",
                Map.of("taskNo", entity.getTaskNo(), "repoId", String.valueOf(entity.getRepoId())));
        return TaskView.of(entity, project.getName(), repo.getName());
    }

    /**
     * 修改扫描任务：不允许变更所属项目与仓库，其余字段按需覆盖。
     */
    @Transactional(rollbackFor = Exception.class)
    public TaskView update(Long id, ScanTask patch) {
        ScanTask task = requireTask(id);
        projectGuard.check(task.getProjectId());
        if (patch.getName() != null) {
            if (patch.getName().isBlank()) {
                throw BizException.invalid("任务名称不能为空");
            }
            task.setName(patch.getName().trim());
        }
        if (patch.getBranch() != null) {
            if (patch.getBranch().isBlank()) {
                throw BizException.invalid("目标分支不能为空");
            }
            task.setBranch(patch.getBranch().trim());
        }
        if (patch.getScanScope() != null) {
            validateScope(patch.getScanScope());
            task.setScanScope(patch.getScanScope().toUpperCase());
        }
        if (patch.getTriggerType() != null || patch.getCronExpr() != null) {
            String trigger = patch.getTriggerType() == null ? task.getTriggerType()
                    : patch.getTriggerType().toUpperCase();
            String cron = patch.getCronExpr() == null ? task.getCronExpr() : patch.getCronExpr();
            validateTrigger(trigger, cron);
            task.setTriggerType(trigger);
            task.setCronExpr(cron);
        }
        if (patch.getRuleSetId() != null) {
            task.setRuleSetId(patch.getRuleSetId());
        }
        if (patch.getGateConfigId() != null) {
            task.setGateConfigId(patch.getGateConfigId());
        }
        if (patch.getPathInclude() != null) {
            task.setPathInclude(patch.getPathInclude());
        }
        if (patch.getPathExclude() != null) {
            task.setPathExclude(patch.getPathExclude());
        }
        if (patch.getTimeoutSeconds() != null) {
            if (patch.getTimeoutSeconds() < 1) {
                throw BizException.invalid("执行超时时间必须大于 0");
            }
            task.setTimeoutSeconds(patch.getTimeoutSeconds());
        }
        if (patch.getPriority() != null) {
            if (patch.getPriority() < 1 || patch.getPriority() > 9) {
                throw BizException.invalid("优先级取值为 1-9");
            }
            task.setPriority(patch.getPriority());
        }
        if (patch.getEnabled() != null) {
            task.setEnabled(patch.getEnabled());
        }
        taskMapper.updateById(task);
        auditLogWriter.record("SCH", "TASK_UPDATE", "SCAN_TASK", String.valueOf(id), "SUCCESS",
                Map.of("name", task.getName(), "enabled", String.valueOf(task.getEnabled())));
        SysProject project = projectMapper.selectById(task.getProjectId());
        RepoRepository repo = task.getRepoId() == null ? null : repoMapper.selectById(task.getRepoId());
        return TaskView.of(task, project == null ? null : project.getName(),
                repo == null ? null : repo.getName());
    }

    /**
     * 删除扫描任务：存在排队或执行中的执行记录时拒绝，返回 CS-SCH-3002。
     */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        ScanTask task = requireTask(id);
        projectGuard.check(task.getProjectId());
        Long activeRuns = runMapper.selectCount(new LambdaQueryWrapper<ScanRun>()
                .eq(ScanRun::getTaskId, id)
                .in(ScanRun::getStatus, "QUEUED", "RUNNING"));
        if (activeRuns != null && activeRuns > 0) {
            throw new BizException(ErrorCodes.SCH_RUN_CONFLICT, "任务存在排队或执行中的扫描，暂不能删除");
        }
        taskMapper.deleteById(id);
        auditLogWriter.record("SCH", "TASK_DELETE", "SCAN_TASK", String.valueOf(id), "SUCCESS",
                Map.of("taskNo", String.valueOf(task.getTaskNo())));
    }

    /**
     * 校验任务存在，不存在抛 CS-SCH-3001。
     */
    public ScanTask requireTask(Long id) {
        if (id == null) {
            throw BizException.invalid("任务 ID 不能为空");
        }
        ScanTask task = taskMapper.selectById(id);
        if (task == null) {
            throw new BizException(ErrorCodes.SCH_TASK_NOT_FOUND, "扫描任务不存在");
        }
        return task;
    }

    /** 校验仓库存在且属于指定项目。 */
    private RepoRepository requireRepoOfProject(Long repoId, Long projectId) {
        if (repoId == null) {
            throw BizException.invalid("仓库 ID 不能为空");
        }
        RepoRepository repo = repoMapper.selectById(repoId);
        if (repo == null) {
            throw new BizException(ErrorCodes.SYS_NOT_FOUND, "仓库不存在");
        }
        if (!projectId.equals(repo.getProjectId())) {
            throw new BizException(ErrorCodes.SCH_SCOPE_INVALID, "所选仓库不属于该项目");
        }
        return repo;
    }

    /** 校验扫描范围取值。 */
    private void validateScope(String scanScope) {
        if (scanScope != null && !SCAN_SCOPES.contains(scanScope.trim().toUpperCase())) {
            throw new BizException(ErrorCodes.SCH_SCOPE_INVALID, "扫描范围仅支持 INCREMENTAL/FULL");
        }
    }

    /** 校验触发方式与 Cron 表达式（定时触发必须有合法 Cron）。 */
    private void validateTrigger(String triggerType, String cronExpr) {
        String trigger = triggerType == null ? "MANUAL" : triggerType.trim().toUpperCase();
        if (!TRIGGER_TYPES.contains(trigger)) {
            throw BizException.invalid("触发方式仅支持 MANUAL/COMMIT/SCHEDULE/PIPELINE");
        }
        boolean schedule = "SCHEDULE".equals(trigger);
        if (schedule && (cronExpr == null || cronExpr.isBlank())) {
            throw new BizException(ErrorCodes.SCH_CRON_INVALID, "定时触发必须配置 Cron 表达式");
        }
        if (cronExpr != null && !cronExpr.isBlank()) {
            String[] parts = cronExpr.trim().split("\\s+");
            if (parts.length != 5 && parts.length != 6) {
                throw new BizException(ErrorCodes.SCH_CRON_INVALID, "Cron 表达式需为 5 或 6 段");
            }
        }
    }

    /** 解析启用状态过滤值，无法识别时返回 null 表示不过滤。 */
    private Integer parseEnabled(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String value = status.trim().toUpperCase();
        if ("1".equals(value) || "ENABLED".equals(value) || "ENABLE".equals(value) || "ACTIVE".equals(value)) {
            return 1;
        }
        if ("0".equals(value) || "DISABLED".equals(value) || "DISABLE".equals(value) || "INACTIVE".equals(value)) {
            return 0;
        }
        throw BizException.invalid("status 仅支持 1/0 或 ENABLED/DISABLED");
    }

    /** 批量读取项目名称。 */
    private Map<Long, String> projectNames(List<ScanTask> tasks) {
        Map<Long, String> names = new HashMap<>();
        List<Long> ids = new ArrayList<>(tasks.stream().map(ScanTask::getProjectId)
                .filter(java.util.Objects::nonNull).distinct().toList());
        if (ids.isEmpty()) {
            return names;
        }
        for (SysProject project : projectMapper.selectBatchIds(ids)) {
            names.put(project.getId(), project.getName());
        }
        return names;
    }

    /** 批量读取仓库名称。 */
    private Map<Long, String> repoNames(List<ScanTask> tasks) {
        Map<Long, String> names = new HashMap<>();
        List<Long> ids = new ArrayList<>(tasks.stream().map(ScanTask::getRepoId)
                .filter(java.util.Objects::nonNull).distinct().toList());
        if (ids.isEmpty()) {
            return names;
        }
        for (RepoRepository repo : repoMapper.selectBatchIds(ids)) {
            names.put(repo.getId(), repo.getName());
        }
        return names;
    }
}
