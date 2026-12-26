package com.codesentry.api.onl;

import com.codesentry.common.api.ApiResponse;
import com.codesentry.service.onl.OnlViews;
import com.codesentry.service.onl.OnlineSubscriptionService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 在线订阅接口：订阅详情查询与心跳上报（演示用，不发起真实网络请求）。
 */
@RestController
@RequestMapping("/api/codesentry/v1/online")
@RequiredArgsConstructor
@PreAuthorize("hasRole('SYS_ADMIN')")
public class OnlineController {

    private final OnlineSubscriptionService subscriptionService;

    /** 查询在线订阅，无记录返回 UNSUBSCRIBED。 */
    @GetMapping("/subscription")
    public ApiResponse<OnlViews.SubscriptionView> subscription() {
        return ApiResponse.ok(subscriptionService.current());
    }

    /** 心跳上报：更新最近心跳时间，无订阅时生成演示订阅。 */
    @PostMapping("/subscription/heartbeat")
    public ApiResponse<OnlViews.SubscriptionView> heartbeat() {
        return ApiResponse.ok(subscriptionService.heartbeat());
    }
}
