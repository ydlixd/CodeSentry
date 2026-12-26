package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 角色实体，对应表 sys_role。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_role")
public class SysRole extends BaseEntity {

    /** 角色码 SYS_ADMIN/RULE_ADMIN/PROJECT_OWNER/DEVELOPER/AUDITOR */
    private String roleCode;

    /** 角色中文名 */
    private String name;

    /** 数据范围 ALL/RULE_ALL/PROJECT/READ_ALL */
    private String dataScope;

    /** 角色说明，用于权限配置界面 */
    private String roleDesc;

    /** 权限点集合，逗号分隔，如 user:*,org:* */
    private String permissions;

    /** 1 内置角色不可删除 0 自定义 */
    private Integer builtin;

    /** 1 启用 0 停用 */
    private Integer status;

    /** 排序号，界面按升序展示 */
    private Integer sortNo;
}
