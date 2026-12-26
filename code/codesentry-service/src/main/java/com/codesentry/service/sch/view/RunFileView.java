package com.codesentry.service.sch.view;

import com.codesentry.dao.entity.ScanRunFile;
import lombok.Data;

/**
 * 执行文件明细视图：单文件的命中数与分析状态。
 */
@Data
public class RunFileView {

    private Long id;
    private Long runId;
    private String filePath;
    private String fileHash;
    private String language;
    private Integer lineTotal;
    private Integer lineAnalyzed;
    private Integer issueCount;
    private String engineCode;
    private String status;
    private Integer costMs;
    private String skipReason;

    /**
     * 由实体构建视图。
     */
    public static RunFileView of(ScanRunFile file) {
        RunFileView view = new RunFileView();
        view.setId(file.getId());
        view.setRunId(file.getRunId());
        view.setFilePath(file.getFilePath());
        view.setFileHash(file.getFileHash());
        view.setLanguage(file.getLanguage());
        view.setLineTotal(file.getLineTotal());
        view.setLineAnalyzed(file.getLineAnalyzed());
        view.setIssueCount(file.getIssueCount());
        view.setEngineCode(file.getEngineCode());
        view.setStatus(file.getStatus());
        view.setCostMs(file.getCostMs());
        view.setSkipReason(file.getSkipReason());
        return view;
    }
}
