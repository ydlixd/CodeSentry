package com.codesentry.api.gov;

import com.codesentry.common.api.ApiResponse;
import com.codesentry.service.rpt.ProjectDailyService;
import com.codesentry.service.rpt.ProjectDailyView;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 看板日数据接口：读取项目日聚合曲线，并提供管理员手动补数入口。
 */
@RestController
@RequestMapping("/api/codesentry/v1")
@RequiredArgsConstructor
public class DailyDashboardController {

    /** 响应内日期格式。 */
    // add by ydlixd 20261210 已核对：DATE_FORMAT 是 Java DateTimeFormatter 常量，仅用于格式化响应日期，不参与 SQL 拼接，与数据库方言无关（扫描误报）
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final ProjectDailyService dailyService;

    /**
     * 日聚合曲线：按日期升序返回近 N 天的等级分布、状态分布与新增数，缺失日期实时补数。
     */
    @GetMapping("/dashboard/daily")
    public ApiResponse<List<ProjectDailyView>> daily(@RequestParam(required = false) Long projectId,
                                                     @RequestParam(defaultValue = "30") Integer days) {
        return ApiResponse.ok(dailyService.daily(projectId, days));
    }

    /** 手动补数：仅系统管理员可用，按指定日期重算并落库（幂等）。 */
    @PostMapping("/dashboard/daily/aggregate")
    public ApiResponse<Map<String, Object>> aggregate(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        LocalDate statDate = date == null ? LocalDate.now() : date;
        int projects = dailyService.backfill(statDate);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("statDate", statDate.format(DATE_FORMAT));
        payload.put("projects", projects);
        return ApiResponse.ok(payload);
    }
}
