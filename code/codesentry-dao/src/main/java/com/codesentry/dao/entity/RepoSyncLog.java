package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 仓库同步记录实体，对应表 repo_sync_log。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("repo_sync_log")
public class RepoSyncLog extends BaseEntity {

    /** 仓库 ID */
    private Long repoId;

    /** 项目 ID */
    private Long projectId;

    /** 同步方式 MANUAL/SCHEDULE/WEBHOOK */
    private String syncType;

    /** RUNNING/SUCCESS/FAILED */
    private String status;

    /** 本次同步分支数 */
    private Integer branchCount;

    /** 本次拉取的最新提交 */
    private String commitId;

    /** 耗时毫秒 */
    private Integer durationMs;

    /** 失败原因摘要 */
    private String errorMsg;

    /** 开始时间 */
    private LocalDateTime startedAt;

    /** 结束时间 */
    private LocalDateTime finishedAt;
}
