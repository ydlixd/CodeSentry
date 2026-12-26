package com.codesentry.service.iam.view;

import com.codesentry.dao.entity.SysProjectMember;
import com.codesentry.dao.entity.SysUser;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 项目成员视图：把成员关系与用户展示信息合并，供成员列表直接渲染。
 */
@Data
public class ProjectMemberView {

    private Long id;
    private Long projectId;
    private Long userId;
    private String username;
    private String displayName;
    private String roleCode;
    private String dataScope;
    private LocalDateTime joinedAt;

    /**
     * 由成员关系与用户实体构建视图，用户缺失时只保留用户 ID。
     */
    public static ProjectMemberView of(SysProjectMember member, SysUser user) {
        ProjectMemberView view = new ProjectMemberView();
        view.setId(member.getId());
        view.setProjectId(member.getProjectId());
        view.setUserId(member.getUserId());
        if (user != null) {
            view.setUsername(user.getUsername());
            view.setDisplayName(user.getDisplayName());
        }
        view.setRoleCode(member.getRoleCode());
        view.setDataScope(member.getDataScope());
        view.setJoinedAt(member.getJoinedAt());
        return view;
    }
}
