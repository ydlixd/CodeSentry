package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 规则包实体，对应表 rule_pack。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("rule_pack")
public class RulePack extends BaseEntity {

    /** 规则包编码，如 PACK-BUILTIN */
    private String packCode;

    /** 规则包名称 */
    private String packName;

    /** 包类型 BUILTIN/OFFLINE/ONLINE/CUSTOM */
    private String packType;

    /** 包版本，语义化版本 */
    private String version;

    /** 来源 BUILTIN/IMPORT/SUBSCRIBE */
    private String source;

    /** ACTIVE/INACTIVE/ROLLED_BACK */
    private String status;

    /** 包含规则条目数 */
    private Integer itemCount;

    /** 签名算法 ECDSA-P256/SM2 */
    private String signatureAlg;

    /** Base64 签名值，内置包为空 */
    private String signature;

    /** 包文件 SHA-256 */
    private String checksum;

    /** 发布时间 */
    private LocalDateTime publishedAt;

    /** 说明与变更摘要 */
    private String remark;
}
