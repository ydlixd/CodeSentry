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
 * 问题流转事件实体，对应表 iss_issue_event。
 * <p>该表按 created_at 月分区，主键为 (id, created_at)，主键由应用侧雪花算法生成，故不继承 BaseEntity 而自行声明主键与审计字段。</p>
 */
@Data
@TableName("iss_issue_event")
public class IssIssueEvent {

    /** 雪花主键 */
    @TableId(type = IdType.INPUT)
    private Long id;

    /** 问题 ID */
    private Long issueId;

    /** CREATE/ASSIGN/MARK_FIXED/RETEST_PASS/RETEST_FAIL/CLOSE/REOPEN/FALSE_POSITIVE/WAIVE/COMMENT */
    private String eventType;

    /** 变更前状态 */
    private String fromStatus;

    /** 变更后状态 */
    private String toStatus;

    /** 操作人 */
    private Long operatorId;

    /** 备注、误报理由或复测说明 */
    private String remark;

    /** 扩展载荷，如复测结果定位 */
    private String payloadJson;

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
