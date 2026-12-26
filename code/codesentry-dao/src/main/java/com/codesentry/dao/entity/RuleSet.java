package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 规则集实体，对应表 rule_set。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("rule_set")
public class RuleSet extends BaseEntity {

    /** 规则集名称 */
    private String name;

    /** 规则集编码 */
    private String code;

    /** 所属组织，空为全局 */
    private Long orgId;

    /** GLOBAL/ORG/PROJECT */
    private String scope;

    /** 语言范围 */
    private String languageScope;

    /** 默认门禁配置 */
    private Long gateConfigId;

    /** 是否默认规则集，全局唯一 */
    private Integer isDefault;

    /** 规则集版本，变更即递增 */
    private Integer version;

    /** 1 启用 0 停用 */
    private Integer status;
}
