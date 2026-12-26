package com.codesentry.service.acc.view;

import com.codesentry.dao.entity.RepoRepository;
import com.codesentry.dao.entity.RepoSyncLog;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 仓库同步结果视图：同步状态、分支数量、耗时与最近同步时间。
 */
@Data
public class SyncResultView {

    private Long logId;
    private Long repoId;
    private String syncStatus;
    private Integer branchCount;
    private Long durationMs;
    private LocalDateTime lastSyncAt;
    private String errorMsg;

    /**
     * 由同步记录与仓库实体构建视图。
     */
    public static SyncResultView of(RepoSyncLog log, RepoRepository repo) {
        SyncResultView view = new SyncResultView();
        view.setLogId(log.getId());
        view.setRepoId(log.getRepoId());
        view.setSyncStatus(log.getStatus());
        view.setBranchCount(log.getBranchCount());
        view.setDurationMs(log.getDurationMs() == null ? 0L : log.getDurationMs().longValue());
        view.setLastSyncAt(repo == null ? null : repo.getLastSyncAt());
        view.setErrorMsg(log.getErrorMsg());
        return view;
    }
}
