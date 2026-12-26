package com.codesentry.api.acc.dto;

import com.codesentry.dao.entity.RepoRepository;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 修改仓库请求：credential 非空时新建凭证并换绑。
 */
@Data
public class RepoUpdateRequest {

    /** 仓库显示名。 */
    @Size(max = 128, message = "仓库名称长度不能超过 128")
    private String name;

    /** 本地目录或 Git 地址。 */
    @Size(max = 512, message = "仓库地址长度不能超过 512")
    private String repoUrl;

    /** 默认分支。 */
    @Size(max = 128, message = "默认分支长度不能超过 128")
    private String defaultBranch;

    /** 扫描分支通配表达式。 */
    @Size(max = 256, message = "分支通配长度不能超过 256")
    private String branchPattern;

    /** 主语言。 */
    @Size(max = 16, message = "主语言长度不能超过 16")
    private String language;

    /** 提交触发自动扫描 1 开启 0 关闭。 */
    private Integer autoScan;

    /** 仓库状态 1 启用 0 停用。 */
    private Integer status;

    /** 凭证名称。 */
    @Size(max = 64, message = "凭证名称长度不能超过 64")
    private String credentialName;

    /** 凭证类型 NONE/PASSWORD/SSH_KEY/TOKEN。 */
    @Size(max = 16, message = "凭证类型长度不能超过 16")
    private String credentialType;

    /** 凭证明文，为空表示不换绑凭证。 */
    @Size(max = 4096, message = "凭证长度不能超过 4096")
    private String credential;

    /** Webhook 验签密钥，落库加密。 */
    @Size(max = 128, message = "Webhook 密钥长度不能超过 128")
    private String webhookSecret;

    /**
     * 映射为仓库实体，仅包含本接口允许变更的字段。
     */
    public RepoRepository toEntity() {
        RepoRepository repo = new RepoRepository();
        repo.setName(name);
        repo.setRepoUrl(repoUrl);
        repo.setDefaultBranch(defaultBranch);
        repo.setBranchPattern(branchPattern);
        repo.setLanguage(language);
        repo.setAutoScan(autoScan);
        repo.setStatus(status);
        repo.setWebhookSecret(webhookSecret);
        return repo;
    }
}
