package com.codesentry.api.gate.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 门禁配置保存请求。
 */
@Data
public class GateConfigRequest {

    /** 项目 ID，空表示全局配置。 */
    private Long projectId;

    /** 配置名称。 */
    private String name;

    /** 允许的新增严重级问题数。 */
    @Min(value = 0, message = "严重级阈值不能小于 0")
    @Max(value = 100000, message = "严重级阈值过大")
    private Integer maxCritical;

    /** 允许的新增高危问题数。 */
    @Min(value = 0, message = "高危阈值不能小于 0")
    @Max(value = 100000, message = "高危阈值过大")
    private Integer maxHigh;

    /** 存在严重级即阻断：1 是 0 否。 */
    private Integer blockCritical;

    /** 存在高危即阻断：1 是 0 否。 */
    private Integer blockHigh;

    /** 高危降级为告警：1 是 0 否。 */
    private Integer enableHighWarn;

    /** 中危输出告警：1 是 0 否。 */
    private Integer warnMedium;

    /** 基线问题不计入候选集：1 是 0 否。 */
    private Integer baselineIgnore;

    /** 门禁等待扫描完成的超时秒数。 */
    @Min(value = 30, message = "超时时间不能小于 30 秒")
    @Max(value = 3600, message = "超时时间不能大于 3600 秒")
    private Integer timeoutSeconds;

    /** 超阈值失败策略：BLOCK / WARN。 */
    @Pattern(regexp = "BLOCK|WARN|block|warn", message = "失败策略仅支持 BLOCK / WARN")
    private String failStrategy;
}
