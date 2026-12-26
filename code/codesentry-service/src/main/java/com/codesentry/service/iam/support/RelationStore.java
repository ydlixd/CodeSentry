package com.codesentry.service.iam.support;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 关系表物理删除工具：用户-角色、项目成员两张关联表的唯一索引都包含 deleted 列
 * （如 uk_user_role(user_id, role_id, deleted)），若用逻辑删除则同一关系第二次移除时
 * 会与历史 deleted=1 行冲突。因此关联关系的解除统一走物理删除，聚合根（项目/仓库/任务）
 * 仍保留逻辑删除语义。
 */
@Component
@RequiredArgsConstructor
public class RelationStore {

    private final JdbcTemplate jdbcTemplate;

    /**
     * 清空某用户的全部角色绑定，用于整体替换角色。
     */
    public void clearUserRoles(Long userId) {
        jdbcTemplate.update("DELETE FROM sys_user_role WHERE user_id = ?", userId);
    }

    /**
     * 移除单个项目成员。
     */
    public void removeProjectMember(Long projectId, Long userId) {
        jdbcTemplate.update("DELETE FROM sys_project_member WHERE project_id = ? AND user_id = ?", projectId, userId);
    }

    /**
     * 清空某项目的全部成员，用于项目删除后的关系清理。
     */
    public void clearProjectMembers(Long projectId) {
        jdbcTemplate.update("DELETE FROM sys_project_member WHERE project_id = ?", projectId);
    }
}
