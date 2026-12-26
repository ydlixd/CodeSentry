package com.codesentry.service.acc.view;

import com.codesentry.dao.entity.RepoRepository;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 仓库视图：凭证只返回类型与掩码，密文与明文永不出参。
 */
@Data
public class RepoView {

    private Long id;
    private Long projectId;
    private String projectName;
    private String name;
    private String repoUrl;
    private String protocol;
    private String defaultBranch;
    private String branchPattern;
    private Long credentialId;
    private String credentialType;
    private String credentialMask;
    private String language;
    private String syncStatus;
    private LocalDateTime lastSyncAt;
    private String lastSyncError;
    private Integer autoScan;
    private Integer status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /**
     * 由实体构建视图。
     *
     * @param repo           仓库实体
     * @param projectName    所属项目名称
     * @param credentialType 凭证类型，可为空
     * @param credentialMask 凭证掩码，可为空
     */
    public static RepoView of(RepoRepository repo, String projectName, String credentialType, String credentialMask) {
        RepoView view = new RepoView();
        view.setId(repo.getId());
        view.setProjectId(repo.getProjectId());
        view.setProjectName(projectName);
        view.setName(repo.getName());
        view.setRepoUrl(repo.getRepoUrl());
        view.setProtocol(repo.getProtocol());
        view.setDefaultBranch(repo.getDefaultBranch());
        view.setBranchPattern(repo.getBranchPattern());
        view.setCredentialId(repo.getCredentialId());
        view.setCredentialType(credentialType);
        view.setCredentialMask(credentialMask);
        view.setLanguage(repo.getLanguage());
        view.setSyncStatus(repo.getSyncStatus());
        view.setLastSyncAt(repo.getLastSyncAt());
        view.setLastSyncError(repo.getLastSyncError());
        view.setAutoScan(repo.getAutoScan());
        view.setStatus(repo.getStatus());
        view.setCreatedAt(repo.getCreatedAt());
        view.setUpdatedAt(repo.getUpdatedAt());
        return view;
    }
}
