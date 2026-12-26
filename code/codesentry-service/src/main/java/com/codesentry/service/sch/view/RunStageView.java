package com.codesentry.service.sch.view;

import com.codesentry.dao.entity.ScanRunStage;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 执行阶段视图：展示 PULL/PARSE/ENGINE/NORMALIZE/GATE/REPORT 六个阶段的进度。
 */
@Data
public class RunStageView {

    private Long id;
    private Long runId;
    private String stageCode;
    private String stageName;
    private Integer seqNo;
    private String status;
    private Integer progress;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    private Integer costMs;
    private String detailJson;
    private String errorMsg;

    /**
     * 由实体构建视图。
     */
    public static RunStageView of(ScanRunStage stage) {
        RunStageView view = new RunStageView();
        view.setId(stage.getId());
        view.setRunId(stage.getRunId());
        view.setStageCode(stage.getStageCode());
        view.setStageName(stage.getStageName());
        view.setSeqNo(stage.getSeqNo());
        view.setStatus(stage.getStatus());
        view.setProgress(stage.getProgress());
        view.setStartedAt(stage.getStartedAt());
        view.setFinishedAt(stage.getFinishedAt());
        view.setCostMs(stage.getCostMs());
        view.setDetailJson(stage.getDetailJson());
        view.setErrorMsg(stage.getErrorMsg());
        return view;
    }
}
