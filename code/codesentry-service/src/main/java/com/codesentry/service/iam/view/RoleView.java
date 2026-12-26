package com.codesentry.service.iam.view;

import com.codesentry.dao.entity.SysRole;
import lombok.Data;

/**
 * 角色视图：五类内置角色的码值与数据范围。
 */
@Data
public class RoleView {

    private Long id;
    private String roleCode;
    private String name;
    private String dataScope;
    private String roleDesc;
    private String permissions;
    private Integer builtin;
    private Integer status;
    private Integer sortNo;

    /**
     * 由实体构建视图。
     */
    public static RoleView of(SysRole role) {
        RoleView view = new RoleView();
        view.setId(role.getId());
        view.setRoleCode(role.getRoleCode());
        view.setName(role.getName());
        view.setDataScope(role.getDataScope());
        view.setRoleDesc(role.getRoleDesc());
        view.setPermissions(role.getPermissions());
        view.setBuiltin(role.getBuiltin());
        view.setStatus(role.getStatus());
        view.setSortNo(role.getSortNo());
        return view;
    }
}
