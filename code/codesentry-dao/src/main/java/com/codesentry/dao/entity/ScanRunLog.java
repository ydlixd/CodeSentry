package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 扫描执行明细日志：记录单次执行过程中的关键步骤，供详情页与日志下载使用。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("scan_run_log")
public class ScanRunLog extends BaseEntity {

    /** 执行记录 ID。 */
    private Long runId;

    /** 同一执行内的顺序号，用于稳定排序。 */
    private Integer seqNo;

    /** 阶段编码：PULL / PARSE / LANGUAGE / ENGINE / NORMALIZE / GATE / REPORT。 */
    private String stageCode;

    /** 日志级别：INFO / WARN / ERROR / DEBUG。 */
    private String level;

    /** 日志内容。 */
    private String message;

    /** 记录时间。 */
    private LocalDateTime loggedAt;
}
