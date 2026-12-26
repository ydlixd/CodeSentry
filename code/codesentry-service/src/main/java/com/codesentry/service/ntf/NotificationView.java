package com.codesentry.service.ntf;

import com.codesentry.dao.entity.NtfMessage;

import java.time.LocalDateTime;
import java.util.Locale;

/**
 * 通知视图：站内信对外展示字段，避免直接暴露实体内部审计列。
 *
 * <p>额外提供 {@code link}（前端跳转地址）与 {@code bizLabel}（业务类型中文名），
 * 让通知中心与顶栏弹层都能直接跳转到对应业务详情页，不必在前端重复维护映射。</p>
 */
public record NotificationView(Long id, Long projectId, String channelType, String title, String content,
                               String bizType, Long bizId, String severity, Integer readFlag, LocalDateTime readAt,
                               LocalDateTime sentAt, String sendStatus, String link, String bizLabel) {

    /** 由实体转换视图。 */
    public static NotificationView of(NtfMessage message) {
        return new NotificationView(message.getId(), message.getProjectId(), message.getChannelType(),
                message.getTitle(), message.getContent(), message.getBizType(), message.getBizId(),
                message.getSeverity(), message.getReadFlag(), message.getReadAt(), message.getSentAt(),
                message.getSendStatus(), linkOf(message.getBizType(), message.getBizId()),
                labelOf(message.getBizType()));
    }

    /** 按业务类型拼装前端路由；无对应详情页时返回通知中心列表。 */
    public static String linkOf(String bizType, Long bizId) {
        if (bizType == null) {
            return "/notifications";
        }
        String type = bizType.toUpperCase(Locale.ROOT);
        if (bizId == null) {
            return "/notifications";
        }
        // add by ydlixd 20261210 已核对：本 switch 已含 default 分支（未知类型回通知中心列表），无需补充（扫描误报）
        return switch (type) {
            case "SCAN_DONE", "SCAN_FAILED" -> "/tasks/" + bizId;
            case "REPORT_READY" -> "/reports/" + bizId;
            case "GATE" -> "/gate";
            case "ISSUE" -> "/issues/" + bizId;
            default -> "/notifications";
        };
    }

    /** 业务类型中文名，用于列表分组与筛选。 */
    public static String labelOf(String bizType) {
        if (bizType == null) {
            return "系统消息";
        }
        return switch (bizType.toUpperCase(Locale.ROOT)) {
            case "SCAN_DONE" -> "扫描完成";
            case "SCAN_FAILED" -> "扫描失败";
            case "REPORT_READY" -> "报表就绪";
            case "GATE" -> "门禁判定";
            case "ISSUE" -> "问题流转";
            default -> "系统消息";
        };
    }
}
