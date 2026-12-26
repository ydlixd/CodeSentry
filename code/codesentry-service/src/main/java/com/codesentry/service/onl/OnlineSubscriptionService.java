package com.codesentry.service.onl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.codesentry.common.util.IdGen;
import com.codesentry.dao.entity.OnlSubscription;
import com.codesentry.dao.mapper.OnlSubscriptionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * 在线订阅服务：订阅详情查询与心跳上报。
 * <p>本期不依赖真实网络，心跳仅更新 {@code last_heartbeat_at}；首次心跳在无订阅记录时
 * 生成一条 30 天的演示订阅，便于离线/在线能力演示。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OnlineSubscriptionService {

    /** 演示订阅天数。 */
    private static final int DEMO_DAYS = 30;

    /** 默认租户 ID。 */
    private static final Long DEFAULT_TENANT_ID = 1L;

    /** 产品编码。 */
    private static final String PRODUCT_CODE = "CODESENTRY";

    /** 默认订阅版本。 */
    private static final String DEFAULT_EDITION = "ENTERPRISE";

    /** 订阅状态：生效。 */
    private static final String STATUS_ACTIVE = "ACTIVE";

    /** 订阅状态：宽限。 */
    private static final String STATUS_GRACE = "GRACE";

    /** 订阅状态：过期。 */
    private static final String STATUS_EXPIRED = "EXPIRED";

    private final OnlSubscriptionMapper subscriptionMapper;

    /**
     * 查询当前订阅：无记录返回 UNSUBSCRIBED，已过结束时间返回 EXPIRED。
     *
     * @return 订阅详情
     */
    public OnlViews.SubscriptionView current() {
        OnlSubscription subscription = latest();
        if (subscription == null) {
            return OnlViews.SubscriptionView.unsubscribed();
        }
        return new OnlViews.SubscriptionView(effectiveStatus(subscription), subscription.getEdition(),
                subscription.getChannel(), subscription.getStartAt(), subscription.getEndAt(),
                subscription.getLastHeartbeatAt(), remainingDays(subscription.getEndAt()));
    }

    /**
     * 心跳上报：更新最近心跳时间；无订阅记录时生成一条 30 天的演示订阅。
     *
     * @return 心跳后的订阅详情
     */
    @Transactional(rollbackFor = Exception.class)
    public OnlViews.SubscriptionView heartbeat() {
        LocalDateTime now = LocalDateTime.now();
        OnlSubscription subscription = latest();
        if (subscription == null) {
            subscription = new OnlSubscription();
            subscription.setId(IdGen.nextId());
            subscription.setTenantId(DEFAULT_TENANT_ID);
            subscription.setProductCode(PRODUCT_CODE);
            subscription.setEdition(DEFAULT_EDITION);
            subscription.setStatus(STATUS_ACTIVE);
            subscription.setStartAt(now);
            subscription.setEndAt(now.plusDays(DEMO_DAYS));
            subscription.setLastHeartbeatAt(now);
            subscription.setGraceDays(7);
            subscription.setChannel("STABLE");
            subscription.setAutoUpdate(1);
            subscription.setSeatTotal(200);
            subscription.setSeatUsed(0);
            subscriptionMapper.insert(subscription);
            log.info("已创建演示在线订阅 tenantId={} endAt={}", subscription.getTenantId(),
                    subscription.getEndAt());
            return current();
        }
        subscription.setLastHeartbeatAt(now);
        if (subscription.getEndAt() != null && subscription.getEndAt().isBefore(now)) {
            subscription.setStatus(STATUS_EXPIRED);
        }
        subscriptionMapper.updateById(subscription);
        return current();
    }

    /** 读取最近一条未删除订阅记录（本期为单租户演示，取最新一条即可）。 */
    private OnlSubscription latest() {
        return subscriptionMapper.selectOne(Wrappers.lambdaQuery(OnlSubscription.class)
                .orderByDesc(OnlSubscription::getId)
                .last("LIMIT 1"));
    }

    /** 计算对外状态：ACTIVE/GRACE 且已过结束时间视为 EXPIRED，其余非生效态统一归为 EXPIRED。 */
    private String effectiveStatus(OnlSubscription subscription) {
        String status = subscription.getStatus();
        if (!STATUS_ACTIVE.equals(status) && !STATUS_GRACE.equals(status)) {
            return STATUS_EXPIRED;
        }
        if (subscription.getEndAt() != null && subscription.getEndAt().isBefore(LocalDateTime.now())) {
            return STATUS_EXPIRED;
        }
        return STATUS_ACTIVE;
    }

    /** 剩余天数：按自然日计算，到期后为 0。 */
    private static Integer remainingDays(LocalDateTime endAt) {
        if (endAt == null) {
            return null;
        }
        long days = ChronoUnit.DAYS.between(LocalDate.now(), endAt.toLocalDate());
        return (int) Math.max(0L, days);
    }
}
