package com.codesentry.service.sch.view;

import com.codesentry.dao.entity.ScanTask;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 扫描任务视图：包含所属项目与仓库名称，便于任务列表直接渲染。
 */
@Data
public class TaskView {

    private Long id;
    private String taskNo;
    private Long projectId;
    private String projectName;
    private Long repoId;
    private String repoName;
    private String name;
    private String branch;
    private String scanScope;
    private String triggerType;
    private String cronExpr;
    private Long ruleSetId;
    private Long gateConfigId;
    private String pathInclude;
    private String pathExclude;
    private Integer timeoutSeconds;
    private Integer priority;
    private Boolean enabled;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /**
     * 由实体构建视图，enabled 在库中为 0/1，对外转布尔值。
     */
    public static TaskView of(ScanTask task, String projectName, String repoName) {
        TaskView view = new TaskView();
        view.setId(task.getId());
        view.setTaskNo(task.getTaskNo());
        view.setProjectId(task.getProjectId());
        view.setProjectName(projectName);
        view.setRepoId(task.getRepoId());
        view.setRepoName(repoName);
        view.setName(task.getName());
        view.setBranch(task.getBranch());
        view.setScanScope(task.getScanScope());
        view.setTriggerType(task.getTriggerType());
        view.setCronExpr(task.getCronExpr());
        view.setRuleSetId(task.getRuleSetId());
        view.setGateConfigId(task.getGateConfigId());
        view.setPathInclude(task.getPathInclude());
        view.setPathExclude(task.getPathExclude());
        view.setTimeoutSeconds(task.getTimeoutSeconds());
        view.setPriority(task.getPriority());
        view.setEnabled(task.getEnabled() != null && task.getEnabled() != 0);
        view.setCreatedAt(task.getCreatedAt());
        view.setUpdatedAt(task.getUpdatedAt());
        return view;
    }
}
