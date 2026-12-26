package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 运维告警实体，对应表 op_alert。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("op_alert")
public class OpAlert extends BaseEntity {

    /** 告警编码，如 QUEUE_BACKLOG、OPS-8002 */
    private String alertCode;

    /** 告警级别 INFO/WARNING/CRITICAL */
    private String alertLevel;

    /** 告警标题 */
    private String title;

    /** 告警详情与处置建议 */
    private String content;

    /** 来源 SYSTEM/QUEUE/ENGINE/STORAGE */
    private String source;

    /** 对象类型 ENGINE/RUN/QUEUE */
    private String objectType;

    /** 对象 ID */
    private String objectId;

    /** FIRING/ACKNOWLEDGED/RESOLVED */
    private String status;

    /** 触发时间 */
    private LocalDateTime firedAt;

    /** 确认人用户 ID */
    private Long acknowledgedBy;

    /** 确认时间 */
    private LocalDateTime acknowledgedAt;

    /** 解决人用户 ID */
    private Long resolvedBy;

    /** 解决时间 */
    private LocalDateTime resolvedAt;

    /** 处置说明 */
    private String resolveRemark;
}
