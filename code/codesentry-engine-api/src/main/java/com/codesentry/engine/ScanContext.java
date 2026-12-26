package com.codesentry.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 扫描上下文：描述一次引擎分析所需的执行记录、仓库路径、文件清单、规则集与资源限额。
 * <p>该对象由扫描执行器构造，引擎只读，不得回写。</p>
 */
public class ScanContext {

    /** 执行记录 ID。 */
    private final Long runId;

    /** 项目 ID。 */
    private final Long projectId;

    /** 仓库工作目录绝对路径。 */
    private final String workspacePath;

    /** 待分析文件清单，路径为仓库内相对路径。 */
    private final List<FileRef> files;

    /** 生效规则清单。 */
    private final List<RuleSpec> rules;

    /** 单文件大小上限（KB）。 */
    private final int maxFileSizeKb;

    /** 单引擎超时（秒）。 */
    private final int timeoutSeconds;

    public ScanContext(Long runId,
                       Long projectId,
                       String workspacePath,
                       List<FileRef> files,
                       List<RuleSpec> rules,
                       int maxFileSizeKb,
                       int timeoutSeconds) {
        this.runId = runId;
        this.projectId = projectId;
        this.workspacePath = workspacePath;
        this.files = files == null ? Collections.emptyList() : new ArrayList<>(files);
        this.rules = rules == null ? Collections.emptyList() : new ArrayList<>(rules);
        this.maxFileSizeKb = maxFileSizeKb <= 0 ? 1024 : maxFileSizeKb;
        this.timeoutSeconds = timeoutSeconds <= 0 ? 300 : timeoutSeconds;
    }

    public Long getRunId() {
        return runId;
    }

    public Long getProjectId() {
        return projectId;
    }

    public String getWorkspacePath() {
        return workspacePath;
    }

    public List<FileRef> getFiles() {
        return Collections.unmodifiableList(files);
    }

    public List<RuleSpec> getRules() {
        return Collections.unmodifiableList(rules);
    }

    public int getMaxFileSizeKb() {
        return maxFileSizeKb;
    }

    public int getTimeoutSeconds() {
        return timeoutSeconds;
    }

    /** 单文件大小上限（字节）。 */
    public long maxFileSizeBytes() {
        return (long) maxFileSizeKb * 1024L;
    }
}
