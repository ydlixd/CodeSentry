package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 项目成员实体，对应表 sys_project_member。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_project_member")
public class SysProjectMember extends BaseEntity {

    /** 项目 ID */
    private Long projectId;

    /** 用户 ID */
    private Long userId;

    /** 项目内角色，取值见角色字典 */
    private String roleCode;

    /** 数据范围 PROJECT/ALL/READONLY */
    private String dataScope;

    /** 加入时间 */
    private LocalDateTime joinedAt;
}
