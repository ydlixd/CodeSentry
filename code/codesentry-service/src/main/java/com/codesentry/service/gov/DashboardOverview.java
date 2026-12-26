package com.codesentry.service.gov;

import lombok.Data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 看板总览：问题总数、五级风险分布与状态分布。
 */
@Data
public class DashboardOverview {

    /** 问题总数。 */
    private long total;

    /** 五级风险分布，缺失等级补 0。 */
    private Map<String, Long> severity = new LinkedHashMap<>();

    /** 项目总数（工作台头部展示）。 */
    private long projectTotal;

    /** 仓库总数（工作台头部展示）。 */
    private long repoTotal;

    /** 状态分布，缺失状态补 0。 */
    private Map<String, Long> status = new LinkedHashMap<>();
}
