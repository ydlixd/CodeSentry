package com.codesentry.service.gate;

import lombok.Data;

/**
 * 门禁配置保存命令：门禁阈值、失败策略与超时设置。
 */
@Data
public class GateConfigCommand {

    /** 项目 ID，空表示全局配置。 */
    private Long projectId;

    /** 配置名称。 */
    private String name;

    /** 允许的新增严重级问题数。 */
    private Integer maxCritical;

    /** 允许的新增高危问题数。 */
    private Integer maxHigh;

    /** 存在严重级即阻断。 */
    private Integer blockCritical;

    /** 存在高危即阻断。 */
    private Integer blockHigh;

    /** 高危降级为告警。 */
    private Integer enableHighWarn;

    /** 中危输出告警。 */
    private Integer warnMedium;

    /** 基线问题不计入候选集。 */
    private Integer baselineIgnore;

    /** 门禁等待扫描完成的超时秒数。 */
    private Integer timeoutSeconds;

    /** 超阈值失败策略：BLOCK / WARN。 */
    private String failStrategy;
}
