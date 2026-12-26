package com.codesentry.service.gate;

import com.codesentry.dao.entity.GateConfig;
import lombok.Data;

/**
 * 门禁配置视图：返回数据库配置与失败策略（失败策略存放于 sys_config，避免扩展表结构）。
 */
@Data
public class GateConfigView {

    /** 门禁配置，可能为未落库的默认值。 */
    private GateConfig config;

    /** 超阈值失败策略：BLOCK / WARN。 */
    private String failStrategy;
}
