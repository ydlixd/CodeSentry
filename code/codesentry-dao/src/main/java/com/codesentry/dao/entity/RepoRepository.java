package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 代码仓库实体，对应表 repo_repository。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("repo_repository")
public class RepoRepository extends BaseEntity {

    /** 所属项目 */
    private Long projectId;

    /** 仓库显示名 */
    private String name;

    /** Git 地址，支持 http/https/ssh */
    private String repoUrl;

    /** HTTPS/SSH */
    private String protocol;

    /** 默认分支 */
    private String defaultBranch;

    /** 扫描分支通配，如 release/*,main */
    private String branchPattern;

    /** 凭证 ID，公开仓库为空 */
    private Long credentialId;

    /** 主语言，取值见 language 枚举 */
    private String language;

    /** IDLE/SYNCING/SUCCESS/FAILED */
    private String syncStatus;

    /** 最近成功同步时间 */
    private LocalDateTime lastSyncAt;

    /** 最近失败原因，最多 512 字符 */
    private String lastSyncError;

    /** 远端 Webhook ID，用于注销 */
    private String webhookId;

    /** Webhook 验签密钥，加密存储 */
    private String webhookSecret;

    /** 提交触发自动扫描开关 */
    private Integer autoScan;

    /** 1 启用 0 停用 */
    private Integer status;
}
