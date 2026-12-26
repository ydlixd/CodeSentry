package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 执行记录实体，对应表 scan_run。
 * <p>该表按 created_at 月分区，主键为 (id, created_at)，主键由应用侧雪花算法生成，故不继承 BaseEntity 而自行声明主键与审计字段。</p>
 */
@Data
@TableName("scan_run")
public class ScanRun {

    /** 雪花主键 */
    @TableId(type = IdType.INPUT)
    private Long id;

    /** 执行编号 R+yyyMMdd+6 位序号 */
    private String runNo;

    /** 任务定义 ID */
    private Long taskId;

    /** 项目 ID（冗余，便于分区内查询） */
    private Long projectId;

    /** 仓库 ID */
    private Long repoId;

    /** 扫描分支 */
    private String branch;

    /** 增量基线 commit */
    private String baseCommit;

    /** 本次扫描 commit */
    private String headCommit;

    /** INCREMENTAL/FULL */
    private String scanScope;

    /** 触发方式 */
    private String triggerType;

    /** QUEUED/RUNNING/SUCCESS/FAILED/TIMEOUT/CANCELED */
    private String status;

    /** 当前阶段名，用于断点续跑 */
    private String stage;

    /** 入队时间 */
    private LocalDateTime queuedAt;

    /** 开始执行时间 */
    private LocalDateTime startedAt;

    /** 结束时间 */
    private LocalDateTime finishedAt;

    /** 待扫描文件数 */
    private Integer fileTotal;

    /** 已扫描文件数 */
    private Integer fileScanned;

    /** 本次执行严重级问题数（扫描结束时写入，历史执行可能为 0） */
    private Integer criticalCnt;

    /** 本次执行高危级问题数 */
    private Integer highCnt;

    /** 本次执行中危级问题数 */
    private Integer mediumCnt;

    /** 本次执行低危级问题数 */
    private Integer lowCnt;

    /** 本次执行提示级问题数 */
    private Integer infoCnt;

    /** 命中问题数 */
    private Integer issueTotal;

    /** 新增问题数 */
    private Integer newIssueTotal;

    /** 启用规则与参数快照，含 hash 键 */
    private String ruleSnapshotJson;

    /** 规则快照 SHA-256，由 rule_snapshot_json 的 $.hash 生成 */
    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private String ruleSnapshotHash;

    /** PASS/BLOCK/WARN/NOT_READY */
    private String gateResult;

    /** 失败原因摘要 */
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
