package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 规则集启用项实体，对应表 rule_set_item。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("rule_set_item")
public class RuleSetItem extends BaseEntity {

    /** 规则集 ID */
    private Long ruleSetId;

    /** 规则 ID */
    private String ruleId;

    /** 1 启用 0 停用 */
    private Integer enabled;

    /** 等级覆盖，空则用规则默认 */
    private String severityOverride;

    /** 参数覆盖 JSON */
    private String paramOverride;

    /** 排序号 */
    private Integer sortNo;
}
