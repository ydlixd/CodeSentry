package com.codesentry.service.sch.view;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 执行日志视图：引擎日志由引擎写入工作目录，SCH 侧按阶段汇总输出。
 */
@Data
public class RunLogView {

    private Long runId;
    private String stageCode;
    private String level;
    private String message;
    private LocalDateTime loggedAt;

    /**
     * 构建一条日志视图。
     */
    public static RunLogView of(Long runId, String stageCode, String level, String message, LocalDateTime loggedAt) {
        RunLogView view = new RunLogView();
        view.setRunId(runId);
        view.setStageCode(stageCode);
        view.setLevel(level);
        view.setMessage(message);
        view.setLoggedAt(loggedAt);
        return view;
    }
}
