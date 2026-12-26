package com.codesentry.service.iam;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.security.UserContext;
import com.codesentry.dao.entity.SysProjectMember;
import com.codesentry.dao.mapper.SysProjectMemberMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 项目数据范围守卫：SYS_ADMIN 与 AUDITOR 全量放行，其余角色按 sys_project_member 判定。
 * <p>IAM / ACC / SCH 三个域的所有按项目取数的接口都必须先经过本类校验，
 * 避免通过项目 ID 越权访问他人项目数据。</p>
 */
@Component
@RequiredArgsConstructor
public class ProjectGuard {

    /** 项目负责人角色码，用于写权限判定。 */
    public static final String PROJECT_OWNER = "PROJECT_OWNER";

    private final SysProjectMemberMapper projectMemberMapper;

    /**
     * 校验当前用户对指定项目的数据权限，不通过抛 CS-IAM-1003。
     */
    public void check(Long projectId) {
        if (projectId == null) {
            throw BizException.invalid("项目 ID 不能为空");
        }
        if (UserContext.isAdmin() || UserContext.isAuditor()) {
            return;
        }
        if (!isMember(projectId, UserContext.currentUserId())) {
            throw new BizException(ErrorCodes.IAM_NO_PROJECT_ACCESS, "无权访问该项目数据");
        }
    }

    /**
     * 当前用户可访问的项目 ID 集合，返回 null 表示不受限（系统管理员 / 审计人员）。
     * <p>非管理员且未加入任何项目时返回空集合，调用方据此直接返回空分页。</p>
     */
    public Set<Long> accessibleProjectIds() {
        if (UserContext.isAdmin() || UserContext.isAuditor()) {
            return null;
        }
        List<SysProjectMember> members = projectMemberMapper.selectList(
                new LambdaQueryWrapper<SysProjectMember>()
                        .eq(SysProjectMember::getUserId, UserContext.currentUserId()));
        Set<Long> ids = new LinkedHashSet<>();
        for (SysProjectMember member : members) {
            if (member.getProjectId() != null) {
                ids.add(member.getProjectId());
            }
        }
        return ids;
    }

    /**
     * 判断当前用户是否为指定项目成员。
     */
    public boolean isMember(Long projectId, Long userId) {
        if (projectId == null || userId == null) {
            return false;
        }
        Long count = projectMemberMapper.selectCount(new LambdaQueryWrapper<SysProjectMember>()
                .eq(SysProjectMember::getProjectId, projectId)
                .eq(SysProjectMember::getUserId, userId));
        return count != null && count > 0;
    }

    /**
     * 判断当前用户是否在项目中拥有指定角色（如 PROJECT_OWNER）。
     */
    public boolean hasRoleInProject(Long projectId, String roleCode) {
        if (projectId == null || roleCode == null || roleCode.isBlank()) {
            return false;
        }
        Long count = projectMemberMapper.selectCount(new LambdaQueryWrapper<SysProjectMember>()
                .eq(SysProjectMember::getProjectId, projectId)
                .eq(SysProjectMember::getUserId, UserContext.currentUserId())
                .eq(SysProjectMember::getRoleCode, roleCode));
        return count != null && count > 0;
    }
}
