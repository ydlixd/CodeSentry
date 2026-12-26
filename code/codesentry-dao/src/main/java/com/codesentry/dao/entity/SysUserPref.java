package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户界面偏好实体，对应表 sys_user_pref。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_user_pref")
public class SysUserPref extends BaseEntity {

    /** 用户 ID，一名用户一行 */
    private Long userId;

    /** 主题模式 LIGHT/DARK/AUTO */
    private String themeMode;

    /** 主题色 BLUE/CYAN/INDIGO/GREEN/PURPLE/ORANGE */
    private String themeColor;

    /** IANA 时区，决定顶栏时间与列表时间展示 */
    private String timezone;

    /** 是否显示顶栏系统时间 */
    private Integer showClock;

    /** 列表默认页大小，取值 10/20/50/100 */
    private Integer pageSize;

    /** 界面语言 */
    private String language;
}
