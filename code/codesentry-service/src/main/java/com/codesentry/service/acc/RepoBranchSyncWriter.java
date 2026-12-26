package com.codesentry.service.acc;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.codesentry.common.util.IdGen;
import com.codesentry.dao.entity.RepoBranch;
import com.codesentry.dao.entity.RepoRepository;
import com.codesentry.dao.entity.RepoSyncLog;
import com.codesentry.dao.mapper.RepoBranchMapper;
import com.codesentry.dao.mapper.RepoRepositoryMapper;
import com.codesentry.dao.mapper.RepoSyncLogMapper;
import com.codesentry.service.acc.view.SyncResultView;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 仓库同步落库器：把「拉取分支清单」这类外部 IO 与数据库写入分离，
 * 每一步写入独立事务，保证拉取失败时也能留下 FAILED 的同步记录。
 */
@Component
@RequiredArgsConstructor
public class RepoBranchSyncWriter {

    /** 同步状态：空闲。 */
    public static final String STATUS_IDLE = "IDLE";

    /** 同步状态：同步中。 */
    public static final String STATUS_SYNCING = "SYNCING";

    /** 同步状态：成功。 */
    public static final String STATUS_SUCCESS = "SUCCESS";

    /** 同步状态：失败。 */
    public static final String STATUS_FAILED = "FAILED";

    private static final int MAX_BRANCH_NAME = 128;
    private static final int MAX_COMMIT_MESSAGE = 512;
    private static final int MAX_COMMITTER = 64;

    private final RepoRepositoryMapper repoMapper;
    private final RepoBranchMapper branchMapper;
    private final RepoSyncLogMapper syncLogMapper;

    /**
     * 开始同步：写 RUNNING 同步记录并把仓库置为 SYNCING。
     */
    @Transactional(rollbackFor = Exception.class)
    public RepoSyncLog start(RepoRepository repo, String syncType) {
        LocalDateTime now = LocalDateTime.now();
        RepoSyncLog row = new RepoSyncLog();
        row.setId(IdGen.nextId());
        row.setRepoId(repo.getId());
        row.setProjectId(repo.getProjectId());
        row.setSyncType(syncType);
        row.setStatus("RUNNING");
        row.setBranchCount(0);
        row.setDurationMs(0);
        row.setStartedAt(now);
        syncLogMapper.insert(row);
        repoMapper.update(null, new LambdaUpdateWrapper<RepoRepository>()
                .eq(RepoRepository::getId, repo.getId())
                .set(RepoRepository::getSyncStatus, STATUS_SYNCING));
        repo.setSyncStatus(STATUS_SYNCING);
        return row;
    }

    /**
     * 同步成功：按分支名增量写入 repo_branch，缺失分支置为已删除，回填仓库与日志。
     */
    @Transactional(rollbackFor = Exception.class)
    public SyncResultView finishSuccess(RepoRepository repo, RepoSyncLog log,
                                        List<RepoConnector.BranchInfo> branches, long costMs) {
        LocalDateTime now = LocalDateTime.now();
        List<RepoBranch> existing = branchMapper.selectList(
                new LambdaQueryWrapper<RepoBranch>().eq(RepoBranch::getRepoId, repo.getId()));
        Map<String, RepoBranch> byName = new LinkedHashMap<>();
        for (RepoBranch row : existing) {
            byName.put(row.getBranchName(), row);
        }
        Set<String> pulled = new LinkedHashSet<>();
        String headCommit = null;
        for (RepoConnector.BranchInfo info : branches) {
            String name = cut(info.name(), MAX_BRANCH_NAME);
            if (name == null || name.isBlank() || !pulled.add(name)) {
                continue;
            }
            RepoBranch row = byName.get(name);
            boolean insert = row == null;
            if (insert) {
                row = new RepoBranch();
                row.setId(IdGen.nextId());
                row.setRepoId(repo.getId());
                row.setProjectId(repo.getProjectId());
                row.setBranchName(name);
            }
            row.setIsDefault(info.isDefault() ? 1 : 0);
            row.setCommitId(cut(info.commitId(), 64));
            row.setCommitShort(cut(info.commitShort(), 16));
            row.setCommitMessage(cut(info.message(), MAX_COMMIT_MESSAGE));
            row.setCommitter(cut(info.committer(), MAX_COMMITTER));
            row.setCommittedAt(info.committedAt());
            row.setLastSyncAt(now);
            row.setStatus(1);
            if (insert) {
                branchMapper.insert(row);
            } else {
                branchMapper.updateById(row);
            }
            if (headCommit == null) {
                headCommit = info.commitId();
            }
        }
        // 远端已删除的分支：保留历史行但标记 status=0，便于界面区分
        for (RepoBranch row : existing) {
            if (!pulled.contains(row.getBranchName())) {
                row.setStatus(0);
                row.setLastSyncAt(now);
                branchMapper.updateById(row);
            }
        }
        repoMapper.update(null, new LambdaUpdateWrapper<RepoRepository>()
                .eq(RepoRepository::getId, repo.getId())
                .set(RepoRepository::getSyncStatus, STATUS_SUCCESS)
                .set(RepoRepository::getLastSyncAt, now)
                .set(RepoRepository::getLastSyncError, null));
        log.setStatus("SUCCESS");
        log.setBranchCount(pulled.size());
        log.setCommitId(cut(headCommit, 64));
        log.setDurationMs((int) Math.min(costMs, Integer.MAX_VALUE));
        log.setFinishedAt(now);
        syncLogMapper.updateById(log);

        repo.setSyncStatus(STATUS_SUCCESS);
        repo.setLastSyncAt(now);
        repo.setLastSyncError(null);
        return SyncResultView.of(log, repo);
    }

    /**
     * 同步失败：记录失败原因，仓库置为 FAILED，并把 FAILED 日志落库。
     */
    @Transactional(rollbackFor = Exception.class)
    public void finishFailure(RepoRepository repo, RepoSyncLog log, String errorMsg, long costMs) {
        LocalDateTime now = LocalDateTime.now();
        String summary = cut(errorMsg == null ? "未知错误" : errorMsg, 1000);
        repoMapper.update(null, new LambdaUpdateWrapper<RepoRepository>()
                .eq(RepoRepository::getId, repo.getId())
                .set(RepoRepository::getSyncStatus, STATUS_FAILED)
                .set(RepoRepository::getLastSyncError, cut(summary, 500)));
        log.setStatus("FAILED");
        log.setDurationMs((int) Math.min(costMs, Integer.MAX_VALUE));
        log.setFinishedAt(now);
        log.setErrorMsg(summary);
        syncLogMapper.updateById(log);
    }

    private static String cut(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
