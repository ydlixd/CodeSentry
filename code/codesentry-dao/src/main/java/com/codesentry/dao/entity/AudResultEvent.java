package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 结果审计事件实体，对应表 aud_result_event。
 * <p>该表按 occurred_at 月分区，主键为 (id, occurred_at)，主键由应用侧雪花算法生成，故不继承 BaseEntity 而自行声明主键与审计字段。</p>
 */
@Data
@TableName("aud_result_event")
public class AudResultEvent {

    /** 雪花主键，与 occurred_at 组成复合主键 */
    @TableId(type = IdType.INPUT)
    private Long id;

    /** 链内单调序号，按项目分段，Redis 原子递增分配 */
    private Long seqNo;

    /** 归属项目，哈希链的分段依据 */
    private Long projectId;

    /** 归属执行记录，非扫描类动作为空 */
    private Long runId;

    /** 归属问题 */
    private Long issueId;

    /** 审计动作，取值见 audit_action 枚举 */
    private String action;

    /** 操作人用户 ID，系统动作为 0 */
    private Long actorId;

    /** 操作人名称快照，避免改名后历史失真 */
    private String actorName;

    /** 事件来源 UI/API/JOB/IMPORT */
    private String source;

    /** 变更前快照，创建类事件为空 */
    private String beforeJson;

    /** 变更后快照，纯校验类事件为空 */
    private String afterJson;

    /** 操作理由，豁免、名单、误报必填 */
    private String reason;

    /** 前序事件哈希，链首为 64 个 0 */
    private String hashPrev;

    /** 当前事件哈希，SHA-256 十六进制小写 */
    private String hashCur;

    /** 事件发生时间，分区键 */
    private LocalDateTime occurredAt;

    /** 创建人用户 ID */
    @TableField(fill = FieldFill.INSERT)
    private Long createdBy;

    /** 创建时间，UTC */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    /** 最后修改人用户 ID */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updatedBy;

    /** 最后修改时间，UTC，更新时自动刷新 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    /** 逻辑删除标记，0 正常 1 删除 */
    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private Integer deleted;
}
