package com.codesentry.service.aud;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.codesentry.common.enums.Enums;
import com.codesentry.common.security.UserContext;
import com.codesentry.common.util.IdGen;
import com.codesentry.common.util.JsonUtil;
import com.codesentry.dao.entity.AudResultEvent;
import com.codesentry.dao.mapper.AudResultEventMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * 审计链写入器：同一事务内完成"取最大序号 → 读链尾 → 计算哈希 → 插库"，
 * 序号按项目自增；并发冲突由上层 {@link AuditService#record} 捕获后重试。
 */
@Component
@RequiredArgsConstructor
public class AuditChainWriter {

    private final AudResultEventMapper eventMapper;
    private final AuditChainService chainService;

    /** 追加一条审计事件并返回落库实体。 */
    @Transactional(rollbackFor = Exception.class)
    public AudResultEvent append(Long projectId, Long runId, Long issueId, Enums.AuditAction action, String reason,
                                 Object before, Object after) {
        long project = projectId == null ? 0L : projectId;
        long issue = issueId == null ? 0L : issueId;
        Long actorId = UserContext.currentUserId();
        String actorName = actorName();
        long seqNo = nextSeqNo(project);
        String hashPrev = seqNo <= 1 ? AuditChainService.GENESIS_HASH : chainService.tailHash(project);
        LocalDateTime occurredAt = LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS);
        String hashCur = chainService.hash(hashPrev, project, seqNo, action.name(), issue, actorId, occurredAt);

        AudResultEvent event = new AudResultEvent();
        event.setId(IdGen.nextId());
        event.setSeqNo(seqNo);
        event.setProjectId(project);
        event.setRunId(runId);
        event.setIssueId(issue);
        event.setAction(action.name());
        event.setActorId(actorId);
        event.setActorName(actorName);
        event.setSource(actorId != null && actorId > 0 ? "UI" : "JOB");
        event.setBeforeJson(JsonUtil.toJson(before));
        event.setAfterJson(JsonUtil.toJson(after));
        event.setReason(truncate(reason, 512));
        event.setHashPrev(hashPrev);
        event.setHashCur(hashCur);
        event.setOccurredAt(occurredAt);
        eventMapper.insert(event);
        return event;
    }

    /** 项目内下一个链序号：SELECT MAX(seq_no) + 1。 */
    private long nextSeqNo(Long projectId) {
        List<Object> values = eventMapper.selectObjs(Wrappers.query(AudResultEvent.class)
                .select("MAX(seq_no)").eq("project_id", projectId));
        if (values == null || values.isEmpty() || values.get(0) == null) {
            return 1L;
        }
        return ((Number) values.get(0)).longValue() + 1L;
    }

    private String actorName() {
        UserContext.UserPrincipal principal = UserContext.current();
        String display = principal.getDisplayName();
        String name = display == null || display.isBlank() ? principal.getUsername() : display;
        return truncate(name == null || name.isBlank() ? "system" : name, 64);
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() > max ? value.substring(0, max) : value;
    }
}
