package com.codesentry.service.sch.view;

import com.codesentry.dao.entity.ScanRun;
import lombok.Data;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 执行记录视图：列表与详情共用，附带项目/仓库/任务名称与耗时。
 */
@Data
public class RunView {

    private Long id;
    private String runNo;
    private Long taskId;
    private String taskName;
    private Long projectId;
    private String projectName;
    private Long repoId;
    private String repoName;
    private String branch;
    private String baseCommit;
    private String headCommit;
    private String scanScope;
    private String triggerType;
    private String status;
    private String stage;
    private LocalDateTime queuedAt;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    private Integer fileTotal;
    private Integer fileScanned;
    private Integer issueTotal;
    private Integer newIssueTotal;
    private String gateResult;
    private String failReason;
    private Long durationMs;
    /** 发起人显示名。 */
    private String creatorName;
    private LocalDateTime createdAt;

    /** 本次执行的按等级问题数（CRITICAL/HIGH/MEDIUM/LOW/INFO），供详情页等级分布使用。 */
    private java.util.Map<String, Long> severityCounts;

    /** 本次执行按状态的问题数，供详情页状态分布图使用。 */
    private java.util.Map<String, Long> statusCounts;

    /** 等级分布是否来自执行快照（false 表示按问题实时统计）。 */
    private boolean severitySnapshot;

    /** 执行类型：FIRST 首扫 / RERUN 重跑。 */
    private String runType;

    /** 执行明细日志（详情接口返回，最多 3000 条）。 */
    private java.util.List<com.codesentry.service.sch.view.RunLogView> logs;

    /**
     * 由实体构建视图。
     *
     * @param run         执行记录
     * @param taskName    任务名称
     * @param projectName 项目名称
     * @param repoName    仓库名称
     */
    public static RunView of(ScanRun run, String taskName, String projectName, String repoName) {
        RunView view = new RunView();
        view.setId(run.getId());
        view.setRunNo(run.getRunNo());
        view.setTaskId(run.getTaskId());
        view.setTaskName(taskName);
        view.setProjectId(run.getProjectId());
        view.setProjectName(projectName);
        view.setRepoId(run.getRepoId());
        view.setRepoName(repoName);
        view.setBranch(run.getBranch());
        view.setBaseCommit(run.getBaseCommit());
        view.setHeadCommit(run.getHeadCommit());
        view.setScanScope(run.getScanScope());
        view.setTriggerType(run.getTriggerType());
        view.setStatus(run.getStatus());
        view.setStage(run.getStage());
        view.setQueuedAt(run.getQueuedAt());
        view.setStartedAt(run.getStartedAt());
        view.setFinishedAt(run.getFinishedAt());
        view.setFileTotal(run.getFileTotal());
        view.setFileScanned(run.getFileScanned());
        view.setIssueTotal(run.getIssueTotal());
        view.setNewIssueTotal(run.getNewIssueTotal());
        view.setGateResult(run.getGateResult());
        view.setFailReason(run.getFailReason());
        view.setDurationMs(computeDuration(run));
        view.setCreatedAt(run.getCreatedAt());
        return view;
    }

    /** 计算执行耗时：已结束取结束减开始，未结束取当前减入队时间。 */
    private static Long computeDuration(ScanRun run) {
        LocalDateTime end = run.getFinishedAt() == null ? LocalDateTime.now() : run.getFinishedAt();
        LocalDateTime begin = run.getStartedAt() == null ? run.getQueuedAt() : run.getStartedAt();
        if (begin == null) {
            return null;
        }
        long millis = Duration.between(begin, end).toMillis();
        return millis < 0 ? 0L : millis;
    }
}
