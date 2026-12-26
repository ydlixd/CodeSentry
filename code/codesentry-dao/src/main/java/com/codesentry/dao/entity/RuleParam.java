package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 规则参数覆盖实体，对应表 rule_param。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("rule_param")
public class RuleParam extends BaseEntity {

    /** 规则 ID */
    private String ruleId;

    /** 规则集 ID，空为规则级默认值 */
    private Long ruleSetId;

    /** 参数名，与 param_schema 对应 */
    private String paramKey;

    /** 参数值，复杂结构以 JSON 文本存储 */
    private String paramValue;

    /** 值类型 STRING/NUMBER/BOOLEAN/JSON */
    private String valueType;

    /** 参数说明 */
    private String description;
}
