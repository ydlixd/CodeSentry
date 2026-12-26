package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 站内信实体，对应表 ntf_message。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ntf_message")
public class NtfMessage extends BaseEntity {

    /** 接收人用户 ID */
    private Long receiverId;

    /** 关联项目 ID */
    private Long projectId;

    /** 发送渠道 ID */
    private Long channelId;

    /** 渠道类型枚举快照 */
    private String channelType;

    /** 消息标题 */
    private String title;

    /** 消息正文，纯文本或简易富文本 */
    private String content;

    /** 业务类型 ISSUE_ASSIGN/GATE_BLOCK/REPORT_READY */
    private String bizType;

    /** 业务对象 ID */
    private Long bizId;

    /** 严重等级枚举快照 */
    private String severity;

    /** 1 已读 0 未读 */
    private Integer readFlag;

    /** 阅读时间 */
    private LocalDateTime readAt;

    /** 发送时间 */
    private LocalDateTime sentAt;

    /** PENDING/SENT/FAILED */
    private String sendStatus;

    /** 发送失败原因 */
    private String failReason;
}
