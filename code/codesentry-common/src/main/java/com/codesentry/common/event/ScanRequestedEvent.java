package com.codesentry.common.event;

/**
 * 扫描执行请求事件：SCH 模块创建执行记录后发布，DET 模块监听并实际执行扫描。
 * 用事件解耦调度与检测，避免两个模块互相依赖。
 */
public class ScanRequestedEvent {

    private final Long runId;
    private final Long projectId;
    private final Long repoId;

    public ScanRequestedEvent(Long runId, Long projectId, Long repoId) {
        this.runId = runId;
        this.projectId = projectId;
        this.repoId = repoId;
    }

    public Long getRunId() {
        return runId;
    }

    public Long getProjectId() {
        return projectId;
    }

    public Long getRepoId() {
        return repoId;
    }
}
