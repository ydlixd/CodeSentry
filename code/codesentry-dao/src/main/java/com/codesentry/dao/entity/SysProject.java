package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 项目实体，对应表 sys_project。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_project")
public class SysProject extends BaseEntity {

    /** 项目标识，小写字母数字中划线 */
    private String projectKey;

    /** 项目名称 */
    private String name;

    /** 项目描述 */
    private String description;

    /** 所属组织 */
    private Long orgId;

    /** 项目负责人 */
    private Long ownerId;

    /** 绑定的规则集，空则继承全局默认 */
    private Long ruleSetId;

    /** 绑定的门禁配置 */
    private Long gateConfigId;

    /** 语言范围，逗号分隔，空为全部 */
    private String languageScope;

    /** 1 启用 0 归档 */
    private Integer status;

    /** 基线执行记录 ID */
    private Long baselineRunId;

    /** 乐观锁版本号 */
    private Integer version;
}
