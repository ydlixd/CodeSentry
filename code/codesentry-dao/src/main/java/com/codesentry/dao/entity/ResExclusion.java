package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 结果级黑白名单实体，对应表 res_exclusion。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("res_exclusion")
public class ResExclusion extends BaseEntity {

    /** 所属项目，名单不跨项目生效 */
    private Long projectId;

    /** WHITE（抑制）/BLACK（保护） */
    private String exclusionType;

    /** 匹配范围 ISSUE/FINGERPRINT/FILE/RULE */
    private String scope;

    /** 目标值：问题 ID、指纹、路径或规则 ID */
    private String targetRef;

    /** 冗余规则列，按规则检索与统计 */
    private String ruleId;

    /** 冗余路径列，按目录检索与报表标注 */
    private String filePath;

    /** 申请理由，必填且不少于 10 字符 */
    private String reason;

    /** 生效起时间 */
    private LocalDateTime validFrom;

    /** 生效止时间，区间最长 365 天 */
    private LocalDateTime validTo;

    /** PENDING/ACTIVE/EXPIRED/REVOKED */
    private String status;

    /** 申请人用户 ID */
    private Long applyBy;

    /** 审批人，黑名单为规则管理员或系统管理员 */
    private Long approveBy;

    /** 审批时间 */
    private LocalDateTime approveAt;

    /** 累计抑制或保护命中次数，按日批量累加 */
    private Long hitCount;
}
