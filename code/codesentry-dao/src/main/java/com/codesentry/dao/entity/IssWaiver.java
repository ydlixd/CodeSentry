package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 问题豁免实体，对应表 iss_waiver。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("iss_waiver")
public class IssWaiver extends BaseEntity {

    /** 豁免编号 W+yyyMMdd+4 位序号 */
    private String waiverNo;

    /** 问题 ID */
    private Long issueId;

    /** 项目 ID */
    private Long projectId;

    /** 申请人 */
    private Long applicantId;

    /** 审批人 */
    private Long approverId;

    /** 豁免理由，不少于 20 字 */
    private String reason;

    /** 计划修复说明 */
    private String fixPlan;

    /** 生效时间 */
    private LocalDateTime effectiveFrom;

    /** 失效时间 */
    private LocalDateTime effectiveTo;

    /** PENDING/APPROVED/REJECTED/EXPIRED/REVOKED */
    private String status;

    /** 审批意见 */
    private String approveRemark;
}
