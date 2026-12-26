package com.codesentry.service.acc.view;

import com.codesentry.dao.entity.RepoBranch;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 仓库分支视图。
 */
@Data
public class BranchView {

    private Long id;
    private Long repoId;
    private Long projectId;
    private String branchName;
    // add by ydlixd 20261210 原问题：Boolean 包装类型字段使用 is 前缀，JavaBean 规范下 getter 实为 getIsDefault()，与布尔语义命名习惯不一致；
    // 现改为：保留 isDefault 字段名（前端 ReposView/ProjectDetailView 与 types.ts 均按 isDefault 读取，改名会改变 JSON 字段名破坏契约），仅在此说明，不改 getter/setter
    private Boolean isDefault;
    private String commitId;
    private String commitShort;
    private String commitMessage;
    private String committer;
    private LocalDateTime committedAt;
    private LocalDateTime lastSyncAt;
    private Integer status;

    /**
     * 由实体构建视图，is_default 在库中为 0/1，对外转布尔值。
     */
    public static BranchView of(RepoBranch branch) {
        BranchView view = new BranchView();
        view.setId(branch.getId());
        view.setRepoId(branch.getRepoId());
        view.setProjectId(branch.getProjectId());
        view.setBranchName(branch.getBranchName());
        view.setIsDefault(branch.getIsDefault() != null && branch.getIsDefault() != 0);
        view.setCommitId(branch.getCommitId());
        view.setCommitShort(branch.getCommitShort());
        view.setCommitMessage(branch.getCommitMessage());
        view.setCommitter(branch.getCommitter());
        view.setCommittedAt(branch.getCommittedAt());
        view.setLastSyncAt(branch.getLastSyncAt());
        view.setStatus(branch.getStatus());
        return view;
    }
}
