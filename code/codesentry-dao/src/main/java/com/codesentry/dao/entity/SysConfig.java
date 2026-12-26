package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 系统参数实体，对应表 sys_config。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_config")
public class SysConfig extends BaseEntity {

    /** 参数键，点分小写，如 audit.anchor.202603 */
    private String configKey;

    /** 参数值，结构化值以 JSON 文本存储 */
    private String configValue;

    /** 值类型 STRING/NUMBER/BOOLEAN/JSON */
    private String valueType;

    /** 分组 SCAN/ENGINE/AUDIT/REPORT/NOTIFY/COMMON */
    private String configGroup;

    /** 参数说明，界面展示 */
    private String description;

    /** 1 内置参数不可删除 */
    private Integer builtin;

    /** 1 允许界面修改 0 只读 */
    private Integer editable;
}
