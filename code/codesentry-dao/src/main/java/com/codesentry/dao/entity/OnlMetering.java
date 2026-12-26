package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 在线计量实体，对应表 onl_metering。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("onl_metering")
public class OnlMetering extends BaseEntity {

    /** 租户 ID */
    private Long tenantId;

    /** 计量日期，UTC 日 */
    private LocalDate statDate;

    /** 计量项 SCAN_RUN/USER_ACTIVE/REPO_COUNT/ISSUE_COUNT */
    private String metricType;

    /** 计量值 */
    private BigDecimal metricValue;

    /** 计量单位 COUNT/GB/MS */
    private String unit;

    /** 计量明细 */
    private String detailJson;
}
