package com.codesentry.service.iss;

import com.codesentry.dao.entity.IssIssue;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

/**
 * 问题列表行：在问题实体上追加名单命中标记，供前端展示抑制与保护状态。
 */
@Getter
@Setter
@EqualsAndHashCode(callSuper = true)
public class IssueRow extends IssIssue {

    /** 是否命中白名单，命中后报表与门禁统计中抑制。 */
    private boolean suppressed;

    /** 是否命中黑名单，命中后禁止豁免与误报。 */
    private boolean blackProtected;

    /** 所属项目名称，供清单直接展示与筛选。 */
    private String projectName;

    /** 最近一次执行所属的扫描任务 ID（任务维度筛选与展示）。 */
    private Long taskId;

    /** 扫描任务名称。 */
    private String taskName;
}
