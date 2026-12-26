package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 黑白名单实体，对应表 rule_exclusion。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("rule_exclusion")
public class RuleExclusion extends BaseEntity {

    /** 所属项目 */
    private Long projectId;

    /** 仓库，空为项目级 */
    private Long repoId;

    /** WHITE/BLACK */
    private String exclusionType;

    /** PATH/DIR/RULE/FILE */
    private String matchType;

    /** 匹配值，支持 * 通配 */
    private String matchValue;

    /** 关联规则 ID，按规则排除时必填 */
    private String ruleId;

    /** 申请理由，必填 */
    private String reason;

    /** 生效时间 */
    private LocalDateTime effectiveFrom;

    /** 失效时间，最长 180 天 */
    private LocalDateTime effectiveTo;

    /** ACTIVE/EXPIRED/REVOKED */
    private String status;

    /** 审批人 */
    private Long approverId;
}
