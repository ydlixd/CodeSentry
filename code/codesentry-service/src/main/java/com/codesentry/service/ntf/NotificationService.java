package com.codesentry.service.ntf;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codesentry.common.api.PageQuery;
import com.codesentry.common.api.PageResult;
import com.codesentry.common.enums.Enums;
import com.codesentry.common.error.BizException;
import com.codesentry.common.security.UserContext;
import com.codesentry.common.util.IdGen;
import com.codesentry.dao.entity.NtfMessage;
import com.codesentry.dao.mapper.NtfMessageMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 站内信服务：当前用户通知分页、单条已读、全部已读，并提供给其他域复用的消息投递入口。
 * 消息按接收人隔离，非本人且非系统管理员不可操作他人消息。
 */
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NtfMessageMapper messageMapper;

    /** 分页查询当前用户通知，可按已读标记与业务类型过滤。 */
    public PageResult<NotificationView> list(PageQuery query, Integer readFlag, String bizType) {
        Long receiverId = UserContext.currentUserId();
        Page<NtfMessage> page = new Page<>(query.getPage(), query.getSize());
        Page<NtfMessage> result = messageMapper.selectPage(page, Wrappers.lambdaQuery(NtfMessage.class)
                .eq(NtfMessage::getReceiverId, receiverId)
                .eq(readFlag != null, NtfMessage::getReadFlag, readFlag)
                .eq(StringUtils.hasText(bizType), NtfMessage::getBizType, bizType)
                .and(StringUtils.hasText(query.getKeyword()),
                        w -> w.like(NtfMessage::getTitle, query.getKeyword())
                                .or().like(NtfMessage::getContent, query.getKeyword()))
                .orderByDesc(NtfMessage::getSentAt).orderByDesc(NtfMessage::getId));
        List<NotificationView> items = result.getRecords().stream().map(NotificationView::of).toList();
        return PageResult.of(result.getTotal(), query.getPage(), query.getSize(), items);
    }

    /** 未读统计：总数 + 按业务类型分布，供顶栏角标与通知中心筛选。 */
    public java.util.Map<String, Object> unreadSummary() {
        Long receiverId = UserContext.currentUserId();
        java.util.List<NtfMessage> unread = messageMapper.selectList(Wrappers.lambdaQuery(NtfMessage.class)
                .eq(NtfMessage::getReceiverId, receiverId)
                .eq(NtfMessage::getReadFlag, 0));
        java.util.Map<String, Long> byType = new java.util.LinkedHashMap<>();
        for (NtfMessage message : unread) {
            String key = message.getBizType() == null ? "SYSTEM" : message.getBizType();
            byType.merge(key, 1L, Long::sum);
        }
        java.util.Map<String, Object> summary = new java.util.LinkedHashMap<>();
        summary.put("total", unread.size());
        summary.put("byType", byType);
        return summary;
    }

    /** 单条通知详情，只允许接收人本人或管理员查看。 */
    public NotificationView detail(Long id) {
        NtfMessage message = messageMapper.selectById(id);
        if (message == null) {
            throw BizException.notFound("通知");
        }
        if (!UserContext.currentUserId().equals(message.getReceiverId()) && !UserContext.isAdmin()) {
            throw BizException.forbidden("无权查看他人通知");
        }
        return NotificationView.of(message);
    }

    /** 标记单条通知已读，重复调用幂等。 */
    @Transactional(rollbackFor = Exception.class)
    public NotificationView markRead(Long id) {
        NtfMessage message = messageMapper.selectById(id);
        if (message == null) {
            throw BizException.notFound("通知");
        }
        if (!UserContext.currentUserId().equals(message.getReceiverId()) && !UserContext.isAdmin()) {
            throw BizException.forbidden("无权操作他人通知");
        }
        if (message.getReadFlag() == null || message.getReadFlag() == 0) {
            message.setReadFlag(1);
            message.setReadAt(LocalDateTime.now());
            messageMapper.updateById(message);
        }
        return NotificationView.of(message);
    }

    /** 标记当前用户全部未读通知为已读，返回影响条数。 */
    @Transactional(rollbackFor = Exception.class)
    public int markAllRead() {
        LocalDateTime now = LocalDateTime.now();
        return messageMapper.update(null, Wrappers.lambdaUpdate(NtfMessage.class)
                .eq(NtfMessage::getReceiverId, UserContext.currentUserId())
                .eq(NtfMessage::getReadFlag, 0)
                .set(NtfMessage::getReadFlag, 1)
                .set(NtfMessage::getReadAt, now)
                .set(NtfMessage::getUpdatedAt, now)
                .set(NtfMessage::getUpdatedBy, UserContext.currentUserId()));
    }

    /** 投递站内信（默认 INBOX 渠道），供报表完成等业务事件复用。 */
    @Transactional(rollbackFor = Exception.class)
    public NtfMessage push(Long receiverId, Long projectId, String title, String content, String bizType,
                           Long bizId, String severity) {
        NtfMessage message = new NtfMessage();
        message.setId(IdGen.nextId());
        message.setReceiverId(receiverId == null ? 0L : receiverId);
        message.setProjectId(projectId);
        message.setChannelType(Enums.ChannelType.INBOX.name());
        message.setTitle(title);
        message.setContent(content);
        message.setBizType(bizType);
        message.setBizId(bizId);
        message.setSeverity(severity);
        message.setReadFlag(0);
        message.setSentAt(LocalDateTime.now());
        message.setSendStatus("SENT");
        messageMapper.insert(message);
        return message;
    }
}
