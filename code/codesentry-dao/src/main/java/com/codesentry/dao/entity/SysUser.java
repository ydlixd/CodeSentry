package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户实体，对应表 sys_user。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_user")
public class SysUser extends BaseEntity {

    /** 登录名，唯一，允许字母数字点线 */
    private String username;

    /** 显示名，用于指派与报表 */
    private String displayName;

    /** BCrypt 哈希，外部身份源账号为空 */
    private String passwordHash;

    /** 邮箱，通知使用，脱敏返回 */
    private String email;

    /** 手机号，脱敏返回 */
    private String phone;

    /** 所属组织，引用 sys_org */
    private Long orgId;

    /** 账号来源 LOCAL/LDAP/OIDC */
    private String source;

    /** 1 启用 0 停用 2 锁定 */
    private Integer status;

    /** 连续登录失败次数，达到 5 锁定 */
    private Integer failCount;

    /** 锁定截止时间 */
    private LocalDateTime lockedUntil;

    /** 口令更新时间，用于 90 天过期策略 */
    private LocalDateTime pwdUpdatedAt;

    /** 最近登录时间 */
    private LocalDateTime lastLoginAt;

    /** 展示时区 */
    private String timezone;

    /** 界面语言 */
    private String locale;

    /** 备注 */
    private String remark;
}
