package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 规则变更记录实体，对应表 rule_change_log。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("rule_change_log")
public class RuleChangeLog extends BaseEntity {

    /** 规则 ID */
    private String ruleId;

    /** 规则集 ID，规则集变更时填写 */
    private Long ruleSetId;

    /** 变更类型 CREATE/UPDATE/DELETE/IMPORT/ROLLBACK */
    private String changeType;

    /** 变更字段名，整体变更为空 */
    private String fieldName;

    /** 变更前值 */
    private String beforeValue;

    /** 变更后值 */
    private String afterValue;

    /** 操作人用户 ID */
    private Long operatorId;

    /** 操作人名称快照 */
    private String operatorName;

    /** 变更理由 */
    private String reason;
}
