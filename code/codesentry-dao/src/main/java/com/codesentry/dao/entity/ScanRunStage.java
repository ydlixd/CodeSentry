package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 执行阶段实体，对应表 scan_run_stage。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("scan_run_stage")
public class ScanRunStage extends BaseEntity {

    /** 执行记录 ID */
    private Long runId;

    /** 项目 ID，冗余便于按项目统计 */
    private Long projectId;

    /** 阶段编码 PULL/PARSE/ENGINE/NORMALIZE/GATE/REPORT */
    private String stageCode;

    /** 阶段中文名 */
    private String stageName;

    /** 阶段顺序号，从 1 开始 */
    private Integer seqNo;

    /** QUEUED/RUNNING/SUCCESS/FAILED/SKIPPED */
    private String status;

    /** 阶段进度百分比 0-100 */
    private Integer progress;

    /** 开始时间 */
    private LocalDateTime startedAt;

    /** 结束时间 */
    private LocalDateTime finishedAt;

    /** 耗时毫秒 */
    private Integer costMs;

    /** 阶段明细，如引擎命中数与时序 */
    private String detailJson;

    /** 失败原因摘要 */
    private String errorMsg;
}
