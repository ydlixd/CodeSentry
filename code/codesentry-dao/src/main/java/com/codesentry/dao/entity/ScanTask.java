package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 扫描任务定义实体，对应表 scan_task。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("scan_task")
public class ScanTask extends BaseEntity {

    /** 任务编号 T+yyyMMdd+4 位序号 */
    private String taskNo;

    /** 所属项目 */
    private Long projectId;

    /** 目标仓库 */
    private Long repoId;

    /** 任务名称 */
    private String name;

    /** 目标分支 */
    private String branch;

    /** INCREMENTAL/FULL */
    private String scanScope;

    /** MANUAL/COMMIT/SCHEDULE/PIPELINE */
    private String triggerType;

    /** 定时触发的 Cron 表达式 */
    private String cronExpr;

    /** 规则集，空则用项目绑定规则集 */
    private Long ruleSetId;

    /** 门禁配置 */
    private Long gateConfigId;

    /** 包含路径通配，逗号分隔 */
    private String pathInclude;

    /** 排除路径通配 */
    private String pathExclude;

    /** 执行超时时间 */
    private Integer timeoutSeconds;

    /** 优先级 1 最高 9 最低 */
    private Integer priority;

    /** 是否启用 */
    private Integer enabled;
}
