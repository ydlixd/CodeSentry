package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 在线订阅实体，对应表 onl_subscription。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("onl_subscription")
public class OnlSubscription extends BaseEntity {

    /** 租户 ID */
    private Long tenantId;

    /** 产品编码 */
    private String productCode;

    /** 订阅版本 */
    private String edition;

    /** ACTIVE/GRACE/EXPIRED/SUSPENDED */
    private String status;

    /** 订阅开始 */
    private LocalDateTime startAt;

    /** 订阅结束 */
    private LocalDateTime endAt;

    /** 最近心跳成功时间 */
    private LocalDateTime lastHeartbeatAt;

    /** 宽限天数 */
    private Integer graceDays;

    /** 更新通道 STABLE/BETA/GRAY */
    private String channel;

    /** 已生效的规则/漏洞库版本 */
    private String lastVersion;

    /** 自动更新开关 */
    private Integer autoUpdate;

    /** 授权席位数 */
    private Integer seatTotal;

    /** 已用席位 */
    private Integer seatUsed;
}
