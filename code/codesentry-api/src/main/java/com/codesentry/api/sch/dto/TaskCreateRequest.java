package com.codesentry.api.sch.dto;

import com.codesentry.dao.entity.ScanTask;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新建扫描任务请求。
 */
@Data
public class TaskCreateRequest {

    /** 所属项目。 */
    @NotNull(message = "项目 ID 不能为空")
    private Long projectId;

    /** 目标仓库。 */
    @NotNull(message = "仓库 ID 不能为空")
    private Long repoId;

    /** 任务名称。 */
    @NotBlank(message = "任务名称不能为空")
    @Size(max = 128, message = "任务名称长度不能超过 128")
    private String name;

    /** 目标分支，为空取仓库默认分支。 */
    @Size(max = 128, message = "分支长度不能超过 128")
    private String branch;

    /** 扫描范围 INCREMENTAL/FULL。 */
    @Size(max = 16, message = "扫描范围长度不能超过 16")
    private String scanScope;

    /** 触发方式 MANUAL/COMMIT/SCHEDULE/PIPELINE。 */
    @Size(max = 16, message = "触发方式长度不能超过 16")
    private String triggerType;

    /** 定时触发的 Cron 表达式。 */
    @Size(max = 64, message = "Cron 表达式长度不能超过 64")
    private String cronExpr;

    /** 规则集，空则用项目绑定规则集。 */
    private Long ruleSetId;

    /** 门禁配置。 */
    private Long gateConfigId;

    /** 包含路径通配。 */
    @Size(max = 512, message = "包含路径长度不能超过 512")
    private String pathInclude;

    /** 排除路径通配。 */
    @Size(max = 512, message = "排除路径长度不能超过 512")
    private String pathExclude;

    /** 执行超时时间（秒）。 */
    @Min(value = 1, message = "超时时间必须大于 0")
    private Integer timeoutSeconds;

    /** 优先级 1 最高 9 最低。 */
    @Min(value = 1, message = "优先级取值为 1-9")
    @Max(value = 9, message = "优先级取值为 1-9")
    private Integer priority;

    /** 是否启用。 */
    private Boolean enabled;

    /**
     * 映射为任务实体，布尔启用转数据库 0/1。
     */
    public ScanTask toEntity() {
        ScanTask task = new ScanTask();
        task.setProjectId(projectId);
        task.setRepoId(repoId);
        task.setName(name);
        task.setBranch(branch);
        task.setScanScope(scanScope);
        task.setTriggerType(triggerType);
        task.setCronExpr(cronExpr);
        task.setRuleSetId(ruleSetId);
        task.setGateConfigId(gateConfigId);
        task.setPathInclude(pathInclude);
        task.setPathExclude(pathExclude);
        task.setTimeoutSeconds(timeoutSeconds);
        task.setPriority(priority);
        task.setEnabled(enabled == null ? null : (enabled ? 1 : 0));
        return task;
    }
}
