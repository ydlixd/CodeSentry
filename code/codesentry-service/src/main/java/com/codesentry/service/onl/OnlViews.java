package com.codesentry.service.onl;

import java.time.LocalDateTime;

/**
 * 在线订阅视图集合。
 */
public final class OnlViews {

    private OnlViews() {
    }

    /**
     * 在线订阅详情：无记录时 {@code status=UNSUBSCRIBED}。
     *
     * @param status          UNSUBSCRIBED/ACTIVE/EXPIRED
     * @param planCode        订阅版本编码
     * @param channel         更新通道 STABLE/BETA/GRAY
     * @param notBefore       订阅开始
     * @param notAfter        订阅结束
     * @param lastHeartbeatAt 最近心跳时间
     * @param remainingDays   剩余天数，到期后为 0
     */
    public record SubscriptionView(String status, String planCode, String channel, LocalDateTime notBefore,
                                   LocalDateTime notAfter, LocalDateTime lastHeartbeatAt, Integer remainingDays) {

        /** 未订阅视图：只有状态有值。 */
        public static SubscriptionView unsubscribed() {
            return new SubscriptionView("UNSUBSCRIBED", null, null, null, null, null, null);
        }
    }
}
