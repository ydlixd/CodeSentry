package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 组织实体，对应表 sys_org。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_org")
public class SysOrg extends BaseEntity {

    /** 父组织 ID，0 为根节点 */
    private Long parentId;

    /** 组织编码，全局唯一 */
    private String orgCode;

    /** 组织名称 */
    private String name;

    /** 物化路径，如 /1/11/，用于子树检索 */
    private String orgPath;

    /** 层级，根为 1 */
    private Integer orgLevel;

    /** 负责人用户 ID */
    private Long leaderId;

    /** 同级排序号 */
    private Integer sortNo;

    /** 1 启用 0 停用 */
    private Integer status;

    /** 备注 */
    private String remark;
}
