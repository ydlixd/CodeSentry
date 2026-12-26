package com.codesentry.service.acc.view;

import lombok.Data;

/**
 * Webhook 接收回执：事件落库 ID、处理状态与触发的执行记录。
 */
@Data
public class WebhookAckView {

    private Long eventId;
    private String provider;
    private String eventType;
    private String processStatus;
    private Long scanRunId;
    private String message;

    /**
     * 构建回执。
     */
    public static WebhookAckView of(Long eventId, String provider, String eventType, String processStatus,
                                    Long scanRunId, String message) {
        WebhookAckView view = new WebhookAckView();
        view.setEventId(eventId);
        view.setProvider(provider);
        view.setEventType(eventType);
        view.setProcessStatus(processStatus);
        view.setScanRunId(scanRunId);
        view.setMessage(message);
        return view;
    }
}
