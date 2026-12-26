package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 项目日聚合实体，对应表 rpt_project_daily。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("rpt_project_daily")
public class RptProjectDaily extends BaseEntity {

    /** 项目 ID */
    private Long projectId;

    /** 统计日期，UTC 日 */
    private LocalDate statDate;

    /** 当日新增问题数 */
    private Integer newCnt;

    /** 当日标记修复数 */
    private Integer fixedCnt;

    /** 当日关闭数 */
    private Integer closedCnt;

    /** 日终开放数 */
    private Integer openCnt;

    /** 开放问题中严重级数量 */
    private Integer criticalCnt;

    /** 开放问题中高危数量 */
    private Integer highCnt;

    /** 开放问题中中危数量 */
    private Integer mediumCnt;

    /** 开放问题中低危数量 */
    private Integer lowCnt;

    /** 开放问题中提示数量 */
    private Integer infoCnt;

    /** 当日处于误报状态的问题数 */
    private Integer falsePositive;

    /** 当日处于豁免状态的问题数 */
    private Integer waived;

    /** 当日问题总数（含误报与豁免） */
    private Integer total;

    /** 当日执行次数 */
    private Integer scanRunCnt;

    /** 当日阻断次数 */
    private Integer gateBlockCnt;

    /** 当日重复率加权值 */
    private BigDecimal duplicateRate;

    /** 当日平均环复杂度 */
    private BigDecimal avgComplexity;
}
