package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 在线租户实体，对应表 onl_tenant。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("onl_tenant")
public class OnlTenant extends BaseEntity {

    /** 租户编码，全局唯一 */
    private String tenantCode;

    /** 租户名称 */
    private String tenantName;

    /** 联系人 */
    private String contactName;

    /** 联系邮箱 */
    private String contactEmail;

    /** 订阅版本 STANDARD/ENTERPRISE */
    private String edition;

    /** ACTIVE/SUSPENDED/CLOSED */
    private String status;

    /** 用户数上限 */
    private Integer maxUsers;

    /** 租户到期时间 */
    private LocalDateTime expireAt;

    /** 备注 */
    private String remark;
}
