package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * Webhook 事件实体，对应表 int_webhook_event。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("int_webhook_event")
public class IntWebhookEvent extends BaseEntity {

    /** 归属项目 */
    private Long projectId;

    /** 仓库 ID，未匹配到仓库为空 */
    private Long repoId;

    /** 来源平台 GITHUB/GITLAB/GITEE/GENERIC */
    private String provider;

    /** 远端投递 ID，用于幂等去重 */
    private String deliveryId;

    /** 事件类型 PUSH/MERGE_REQUEST/TAG_PUSH */
    private String eventType;

    /** 引用名，如 refs/heads/main */
    private String refName;

    /** 推送前 commit */
    private String beforeCommit;

    /** 推送后 commit */
    private String afterCommit;

    /** 原始载荷快照，截断至 64 KB */
    private String payloadJson;

    /** 1 验签通过 0 未通过 */
    private Integer signatureValid;

    /** RECEIVED/IGNORED/TRIGGERED/FAILED */
    private String processStatus;

    /** 触发的执行记录 ID */
    private Long scanRunId;

    /** 处理失败原因 */
    private String errorMsg;

    /** 接收时间 */
    private LocalDateTime receivedAt;
}
