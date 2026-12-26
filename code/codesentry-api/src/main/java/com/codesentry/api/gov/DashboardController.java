package com.codesentry.api.gov;

import com.codesentry.common.api.ApiResponse;
import com.codesentry.service.gov.DashboardOverview;
import com.codesentry.service.gov.DashboardService;
import com.codesentry.service.gov.OwnerTodo;
import com.codesentry.service.gov.RuleHotspot;
import com.codesentry.service.gov.TrendPoint;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 看板接口：总览、趋势、责任人待办与规则热点。
 */
@RestController
@RequestMapping("/api/codesentry/v1")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    /** 问题总览：总数、五级分布与状态分布。 */
    @GetMapping("/dashboard/overview")
    public ApiResponse<DashboardOverview> overview(@RequestParam(required = false) Long projectId) {
        return ApiResponse.ok(dashboardService.overview(projectId));
    }

    /** 趋势：近 N 天新增、修复与遗留问题数。 */
    @GetMapping("/dashboard/trend")
    public ApiResponse<List<TrendPoint>> trend(@RequestParam(required = false) Long projectId,
                                               @RequestParam(defaultValue = "14") Integer days) {
        return ApiResponse.ok(dashboardService.trend(projectId, days));
    }

    /** 责任人待办：按责任人聚合未关闭问题。 */
    @GetMapping("/dashboard/owners")
    public ApiResponse<List<OwnerTodo>> owners(@RequestParam(required = false) Long projectId) {
        return ApiResponse.ok(dashboardService.owners(projectId));
    }

    /** 规则热点：按命中问题数倒序。 */
    @GetMapping("/dashboard/rules/top")
    public ApiResponse<List<RuleHotspot>> topRules(@RequestParam(required = false) Long projectId,
                                                   @RequestParam(defaultValue = "10") Integer limit) {
        return ApiResponse.ok(dashboardService.topRules(projectId, limit));
    }
}
