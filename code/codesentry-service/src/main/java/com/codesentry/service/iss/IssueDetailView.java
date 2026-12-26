package com.codesentry.service.iss;

import com.codesentry.dao.entity.IssIssue;
import com.codesentry.dao.entity.IssIssueComment;
import com.codesentry.dao.entity.IssIssueEvent;
import com.codesentry.dao.entity.IssIssueRetest;
import com.codesentry.dao.entity.IssWaiver;
import lombok.Data;

import java.util.List;

/**
 * 问题详情视图：聚合问题本体、名单命中的标记、豁免、复测、事件与评论，供详情页一次拉取。
 */
@Data
public class IssueDetailView {

    /** 问题本体。 */
    private IssIssue issue;

    /** 所属项目名称，供详情页展示（避免前端只拿到项目 ID）。 */
    private String projectName;

    /** 所属仓库名称。 */
    private String repoName;

    /** 是否命中白名单抑制。 */
    private boolean suppressed;

    /** 是否命中黑名单保护。 */
    private boolean blackProtected;

    /** 最近一次豁免申请。 */
    private IssWaiver waiver;

    /** 复测记录，按次数倒序。 */
    private List<IssIssueRetest> retests;

    /** 流转事件，按时间倒序。 */
    private List<IssIssueEvent> events;

    /** 评论，按时间倒序。 */
    private List<IssIssueComment> comments;

    /** 当前状态允许流转的目标状态。 */
    private List<String> allowedTransitions;
}
