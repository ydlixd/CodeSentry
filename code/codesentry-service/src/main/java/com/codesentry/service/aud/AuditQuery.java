package com.codesentry.service.aud;

import java.time.LocalDateTime;

/**
 * 结果审计列表查询条件：项目、执行记录、问题、动作、操作人、时间范围与关键字。
 */
public record AuditQuery(int page, int size, Long projectId, Long runId, Long issueId, String action, Long actorId,
                         LocalDateTime rangeStart, LocalDateTime rangeEnd, String keyword) {
}
