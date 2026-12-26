package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 仓库分支实体，对应表 repo_branch。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("repo_branch")
public class RepoBranch extends BaseEntity {

    /** 仓库 ID */
    private Long repoId;

    /** 项目 ID，冗余便于按项目检索 */
    private Long projectId;

    /** 分支名，如 main、release/1.0 */
    private String branchName;

    /** 1 仓库默认分支 */
    private Integer isDefault;

    /** 最新提交完整 SHA */
    private String commitId;

    /** 最新提交短 SHA，界面展示 */
    private String commitShort;

    /** 最新提交说明 */
    private String commitMessage;

    /** 最新提交作者 */
    private String committer;

    /** 最新提交时间 */
    private LocalDateTime committedAt;

    /** 最近同步时间 */
    private LocalDateTime lastSyncAt;

    /** 1 生效 0 已删除分支 */
    private Integer status;
}
