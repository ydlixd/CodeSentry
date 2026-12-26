package com.codesentry.service.acc;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.codesentry.dao.entity.IntWebhookEvent;
import com.codesentry.dao.mapper.IntWebhookEventMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Webhook 事件落库器：把事件接收与后续触发拆成两个独立事务，
 * 避免触发扫描失败（如并发冲突）回滚已接收的事件记录。
 */
@Component
@RequiredArgsConstructor
public class WebhookEventStore {

    private final IntWebhookEventMapper webhookMapper;

    /**
     * 写入一条 RECEIVED 状态的事件记录。
     */
    @Transactional(rollbackFor = Exception.class)
    public void insert(IntWebhookEvent event) {
        webhookMapper.insert(event);
    }

    /**
     * 回填处理状态、触发的执行记录与失败原因。
     */
    @Transactional(rollbackFor = Exception.class)
    public void finish(Long eventId, String processStatus, Long scanRunId, String errorMsg) {
        webhookMapper.update(null, new LambdaUpdateWrapper<IntWebhookEvent>()
                .eq(IntWebhookEvent::getId, eventId)
                .set(IntWebhookEvent::getProcessStatus, processStatus)
                .set(IntWebhookEvent::getScanRunId, scanRunId)
                .set(IntWebhookEvent::getErrorMsg, errorMsg));
    }
}
