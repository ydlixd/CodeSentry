package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 离线许可实体，对应表 off_license。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("off_license")
public class OffLicense extends BaseEntity {

    /** 授权编号 */
    private String licenseNo;

    /** 授权客户名称 */
    private String customer;

    /** 部署指纹，与本机机器码匹配 */
    private String deployFingerprint;

    /** 授权版本 STANDARD/ENTERPRISE */
    private String edition;

    /** 仓库数上限 */
    private Integer maxRepos;

    /** 用户数上限 */
    private Integer maxUsers;

    /** 并发引擎数上限 */
    private Integer maxEngines;

    /** 签发时间 */
    private LocalDateTime issuedAt;

    /** 到期时间 */
    private LocalDateTime expireAt;

    /** ECDSA-P256 或 SM2 */
    private String signatureAlg;

    /** 许可文件 SHA-256 */
    private String fileHash;

    /** ACTIVE/EXPIRED/REVOKED */
    private String status;

    /** 到期宽限天数 */
    private Integer graceDays;
}
