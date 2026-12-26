package com.codesentry.api.ops;

import com.codesentry.common.api.ApiResponse;
import com.codesentry.service.ops.OpsViews;
import com.codesentry.service.ops.SystemHealthService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 系统接口：健康检查（匿名放行），返回版本、启动时间与数据库连通性。
 */
@RestController
@RequestMapping("/api/codesentry/v1/system")
@RequiredArgsConstructor
public class SystemController {

    private final SystemHealthService systemHealthService;

    /** 健康检查：数据库不可用时返回 DEGRADED 而非抛错，避免探活误判。 */
    @GetMapping("/health")
    public ApiResponse<OpsViews.HealthView> health() {
        return ApiResponse.ok(systemHealthService.health());
    }
}
