package com.codesentry.api.ops;

import com.codesentry.common.api.ApiResponse;
import com.codesentry.service.ops.OpsService;
import com.codesentry.service.ops.OpsViews;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 运维接口：执行队列状态与等待时长、引擎列表与模拟状态、JVM/CPU/磁盘资源占用。
 */
@RestController
@RequestMapping("/api/codesentry/v1/ops")
@RequiredArgsConstructor
public class OpsController {

    private final OpsService opsService;

    /** 队列状态统计与排队明细。 */
    @GetMapping("/queue")
    public ApiResponse<OpsViews.QueueView> queue() {
        return ApiResponse.ok(opsService.queue());
    }

    /** 引擎列表与模拟运行状态。 */
    @GetMapping("/engines")
    public ApiResponse<List<OpsViews.EngineView>> engines() {
        return ApiResponse.ok(opsService.engines());
    }

    /** JVM 内存、CPU 与磁盘占用。 */
    @GetMapping("/resources")
    public ApiResponse<OpsViews.ResourceView> resources() {
        return ApiResponse.ok(opsService.resources());
    }
}
