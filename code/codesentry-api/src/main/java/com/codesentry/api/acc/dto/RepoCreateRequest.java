package com.codesentry.api.acc.dto;

import com.codesentry.dao.entity.RepoRepository;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 接入仓库请求：凭证明文只出现一次，落库由服务层加密并只保留掩码。
 */
@Data
public class RepoCreateRequest {

    /** 所属项目。 */
    @NotNull(message = "项目 ID 不能为空")
    private Long projectId;

    /** 仓库显示名。 */
    @NotBlank(message = "仓库名称不能为空")
    @Size(max = 128, message = "仓库名称长度不能超过 128")
    private String name;

    /** 本地目录或 Git 地址。 */
    @NotBlank(message = "仓库地址不能为空")
    @Size(max = 512, message = "仓库地址长度不能超过 512")
    private String repoUrl;

    /** 默认分支，为空取 main。 */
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

    /** 凭证名称。 */
    @Size(max = 64, message = "凭证名称长度不能超过 64")
    private String credentialName;

    /** 凭证类型 NONE/PASSWORD/SSH_KEY/TOKEN。 */
    @Size(max = 16, message = "凭证类型长度不能超过 16")
    private String credentialType;

    /** 凭证明文。 */
    @Size(max = 4096, message = "凭证长度不能超过 4096")
    private String credential;

    /** Webhook 验签密钥，落库加密。 */
    @Size(max = 128, message = "Webhook 密钥长度不能超过 128")
    private String webhookSecret;

    /**
     * 映射为仓库实体，webhookSecret 以明文写入，由服务层加密后再落库。
     */
    public RepoRepository toEntity() {
        RepoRepository repo = new RepoRepository();
        repo.setProjectId(projectId);
        repo.setName(name);
        repo.setRepoUrl(repoUrl);
        repo.setDefaultBranch(defaultBranch);
        repo.setBranchPattern(branchPattern);
        repo.setLanguage(language);
        repo.setAutoScan(autoScan);
        repo.setWebhookSecret(webhookSecret);
        return repo;
    }
}
