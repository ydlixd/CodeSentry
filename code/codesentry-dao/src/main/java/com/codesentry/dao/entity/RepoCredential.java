package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 仓库凭证实体，对应表 repo_credential。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("repo_credential")
public class RepoCredential extends BaseEntity {

    /** 所属项目，凭证不跨项目复用 */
    private Long projectId;

    /** 凭证名称 */
    private String name;

    /** PASSWORD/SSH_KEY/TOKEN */
    private String authType;

    /** 用户名，SSH 场景为 git */
    private String username;

    /** AES-256-GCM 密文（Base64） */
    private String credentialCipher;

    /** 主密钥版本，用于轮换 */
    private Integer keyVersion;

    /** 展示掩码，如 MASK-abcd */
    private String maskValue;

    /** 凭证到期时间，到期前 7 天告警 */
    private LocalDateTime expireAt;

    /** 最近使用时间 */
    private LocalDateTime lastUsedAt;
}
