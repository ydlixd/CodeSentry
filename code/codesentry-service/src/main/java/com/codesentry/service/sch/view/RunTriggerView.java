package com.codesentry.service.sch.view;

import com.codesentry.dao.entity.ScanRun;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 触发结果视图：立即返回本次执行记录 ID，实际扫描由事件驱动异步执行。
 */
@Data
public class RunTriggerView {

    private Long runId;
    private String runNo;
    private String status;
    private LocalDateTime queuedAt;

    /**
     * 由执行记录构建视图。
     */
    public static RunTriggerView of(ScanRun run) {
        RunTriggerView view = new RunTriggerView();
        view.setRunId(run.getId());
        view.setRunNo(run.getRunNo());
        view.setStatus(run.getStatus());
        view.setQueuedAt(run.getQueuedAt());
        return view;
    }
}
