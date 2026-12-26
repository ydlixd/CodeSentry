package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 离线包实体，对应表 off_package。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("off_package")
public class OffPackage extends BaseEntity {

    /** 包编号，与 manifest 一致 */
    private String packageNo;

    /** RULE/VULN/UPGRADE */
    private String packageType;

    /** 原始文件名 */
    private String fileName;

    /** 字节数 */
    private Long fileSize;

    /** 包版本，语义化版本 */
    private String version;

    /** 签名算法 */
    private String signatureAlg;

    /** Base64 签名值 */
    private String signature;

    /** 清单内容快照 */
    private String manifestJson;

    /** 包含规则或漏洞条目数 */
    private Integer itemCount;

    /** IMPORTED/ACTIVE/ROLLED_BACK/FAILED */
    private String status;

    /** 导入人 */
    private Long importedBy;

    /** 导入时间 */
    private LocalDateTime importedAt;

    /** 有效期，空为长期 */
    private LocalDateTime validUntil;
}
