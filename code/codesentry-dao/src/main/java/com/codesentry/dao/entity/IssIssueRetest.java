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
 * 问题复测实体，对应表 iss_issue_retest。
 * <p>该表按 created_at 月分区，主键为 (id, created_at)，主键由应用侧雪花算法生成，故不继承 BaseEntity 而自行声明主键与审计字段。</p>
 */
@Data
@TableName("iss_issue_retest")
public class IssIssueRetest {

    /** 雪花主键 */
    @TableId(type = IdType.INPUT)
    private Long id;

    /** 问题 ID */
    private Long issueId;

    /** 复测产生的执行记录 */
    private Long runId;

    /** 第几次复测 */
    private Integer retestNo;

    /** QUEUED/RUNNING/PASS/FAIL/ERROR */
    private String status;

    /** 复测命中次数，0 表示通过 */
    private Integer hitCount;

    /** 复测时文件哈希 */
    private String fileHash;

    /** 开始时间 */
    private LocalDateTime startedAt;

    /** 结束时间 */
    private LocalDateTime finishedAt;

    /** 耗时毫秒 */
    private Integer costMs;

    /** 复测失败原因 */
    private String failReason;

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
