package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 报表任务实体，对应表 rpt_report。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("rpt_report")
public class RptReport extends BaseEntity {

    /** 报表编号 P+yyyMMdd+5 位序号 */
    private String reportNo;

    /** 项目 ID，空为跨项目报表 */
    private Long projectId;

    /** INSPECTION/QUALITY/AUDIT */
    private String reportType;

    /** PDF/XLSX */
    private String format;

    /** 模板编码 */
    private String templateCode;

    /** 范围快照：时间区间、项目、等级、规则集 */
    private String scopeJson;

    /** QUEUED/RUNNING/SUCCESS/FAILED/EXPIRED */
    private String status;

    /** 生成进度百分比 */
    private Integer progress;

    /** 关联 rpt_report_file */
    private Long fileId;

    /** 发起人 */
    private Long requestedBy;

    /** 开始时间 */
    private LocalDateTime startedAt;

    /** 完成时间 */
    private LocalDateTime finishedAt;

    /** 文件过期时间，默认 30 天 */
    private LocalDateTime expireAt;

    /** 失败原因 */
    private String errorMsg;
}
