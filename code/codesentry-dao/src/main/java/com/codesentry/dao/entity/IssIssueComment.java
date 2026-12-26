package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 问题评论实体，对应表 iss_issue_comment。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("iss_issue_comment")
public class IssIssueComment extends BaseEntity {

    /** 问题 ID */
    private Long issueId;

    /** 项目 ID，冗余便于数据范围过滤 */
    private Long projectId;

    /** 评论人用户 ID */
    private Long userId;

    /** 父评论 ID，空为顶层评论 */
    private Long parentId;

    /** 评论内容，纯文本，最多 4000 字符 */
    private String content;

    /** 1 内部备注仅项目成员可见 0 公开 */
    private Integer isInternal;
}
