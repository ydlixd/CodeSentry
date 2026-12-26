package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.math.BigDecimal;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 门禁配置实体，对应表 gate_config。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("gate_config")
public class GateConfig extends BaseEntity {

    /** 配置名称 */
    private String name;

    /** 项目 ID，空为全局 */
    private Long projectId;

    /** 存在严重级即阻断 */
    private Integer blockCritical;

    /** 存在高危即阻断 */
    private Integer blockHigh;

    /** 高危降级为告警 */
    private Integer enableHighWarn;

    /** 中危输出告警 */
    private Integer warnMedium;

    /** 基线问题不计入候选集 */
    private Integer baselineIgnore;

    /** 门禁等待扫描完成的超时 */
    private Integer timeoutSeconds;

    /** 允许新增严重级数量 */
    private Integer maxNewCritical;

    /** 允许新增高危数量 */
    private Integer maxNewHigh;

    /** 重复率上限，超限输出告警 */
    private BigDecimal duplicateRateLimit;

    /** 是否全局默认 */
    private Integer isDefault;

    /** 默认配置唯一标记：is_default=1 且未删除时取 1，否则取 NULL（替代部分索引） */
    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private Integer defaultFlag;
}
