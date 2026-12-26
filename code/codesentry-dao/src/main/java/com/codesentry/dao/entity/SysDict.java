package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 字典实体，对应表 sys_dict。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_dict")
public class SysDict extends BaseEntity {

    /** 字典类型，与枚举名一致，如 severity */
    private String dictType;

    /** 字典码，与枚举名一致，如 CRITICAL */
    private String dictCode;

    /** 字典标签，界面展示中文 */
    private String dictLabel;

    /** 字典值，入库取值，与 dict_code 一致 */
    private String dictValue;

    /** 同类型内排序号 */
    private Integer sortNo;

    /** 1 启用 0 停用 */
    private Integer status;

    /** 备注 */
    private String remark;
}
