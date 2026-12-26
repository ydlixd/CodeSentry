package com.codesentry.service.aud;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codesentry.common.api.PageResult;
import com.codesentry.common.enums.Enums;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.dao.entity.AudResultEvent;
import com.codesentry.dao.mapper.AudResultEventMapper;
import com.codesentry.service.contract.ContractTypes;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 结果审计服务：实现跨域契约 {@link ContractTypes.AuditRecorder}，负责事件写链（并发冲突重试 3 次）、
 * 分页查询（附链状态）与问题时间线（整链重算，断裂抛 CS-AUD-1201）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditService implements ContractTypes.AuditRecorder {

    private static final int MAX_ATTEMPTS = 3;

    private final AuditChainWriter writer;
    private final AudResultEventMapper eventMapper;
    private final AuditChainService chainService;

    @Override
    public void record(Long projectId, Long runId, Long issueId, Enums.AuditAction action, String reason,
                       Object before, Object after) {
        if (action == null) {
            throw BizException.invalid("审计动作不能为空");
        }
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                writer.append(projectId, runId, issueId, action, reason, before, after);
                return;
            } catch (DataIntegrityViolationException e) {
                log.warn("审计事件序号冲突，第 {}/{} 次重试 projectId={} action={}", attempt, MAX_ATTEMPTS,
                        projectId, action);
            }
        }
        throw new BizException(ErrorCodes.SYS_INTERNAL, "审计事件写入失败：序号冲突重试 " + MAX_ATTEMPTS + " 次");
    }

    /** 分页查询审计事件，按项目整链校验结果标记每行链状态。 */
    public PageResult<AuditViews.EventView> list(AuditQuery query) {
        Page<AudResultEvent> page = new Page<>(query.page(), query.size());
        LambdaQueryWrapper<AudResultEvent> wrapper = Wrappers.lambdaQuery(AudResultEvent.class)
                .eq(query.projectId() != null, AudResultEvent::getProjectId, query.projectId())
                .eq(query.runId() != null, AudResultEvent::getRunId, query.runId())
                .eq(query.issueId() != null, AudResultEvent::getIssueId, query.issueId())
                .eq(StringUtils.hasText(query.action()), AudResultEvent::getAction, upper(query.action()))
                .eq(query.actorId() != null, AudResultEvent::getActorId, query.actorId())
                .ge(query.rangeStart() != null, AudResultEvent::getOccurredAt, query.rangeStart())
                .le(query.rangeEnd() != null, AudResultEvent::getOccurredAt, query.rangeEnd())
                .and(StringUtils.hasText(query.keyword()), w -> w.like(AudResultEvent::getReason, query.keyword())
                        .or().like(AudResultEvent::getActorName, query.keyword()))
                .orderByDesc(AudResultEvent::getOccurredAt).orderByDesc(AudResultEvent::getSeqNo);
        Page<AudResultEvent> result = eventMapper.selectPage(page, wrapper);
        Map<Long, AuditViews.ChainCheck> checks = new HashMap<>();
        for (AudResultEvent event : result.getRecords()) {
            checks.computeIfAbsent(event.getProjectId(), chainService::verifyProject);
        }
        List<AuditViews.EventView> items = result.getRecords().stream()
                .map(event -> viewOf(event, checks.get(event.getProjectId()))).toList();
        return PageResult.of(result.getTotal(), query.page(), query.size(), items);
    }

    /** 问题时间线：事件按 seq_no 升序，链断裂时抛 CS-AUD-1201 并携带断裂详情。 */
    public AuditViews.Timeline timeline(Long issueId) {
        List<AudResultEvent> events = eventMapper.selectList(Wrappers.lambdaQuery(AudResultEvent.class)
                .eq(AudResultEvent::getIssueId, issueId)
                .orderByAsc(AudResultEvent::getSeqNo));
        if (events.isEmpty()) {
            AuditViews.ChainCheck empty = new AuditViews.ChainCheck(true, 0, 0, AuditChainService.GENESIS_HASH,
                    AuditChainService.GENESIS_HASH, null, null, "该问题暂无审计事件");
            return new AuditViews.Timeline(issueId, List.of(), empty);
        }
        Long projectId = events.get(0).getProjectId();
        AuditViews.ChainCheck chain = chainService.verifyProject(projectId);
        if (!chain.valid()) {
            throw new AuditChainBrokenException(issueId, chain);
        }
        List<AuditViews.EventView> items = events.stream().map(event -> viewOf(event, chain)).toList();
        return new AuditViews.Timeline(issueId, items, chain);
    }

    private AuditViews.EventView viewOf(AudResultEvent event, AuditViews.ChainCheck chain) {
        boolean valid = chain == null || chain.valid() || (chain.brokenSeqNo() != null
                && event.getSeqNo() != null && event.getSeqNo() < chain.brokenSeqNo());
        return new AuditViews.EventView(event.getId(), event.getSeqNo(), event.getProjectId(), event.getRunId(),
                event.getIssueId(), event.getAction(), event.getActorId(), event.getActorName(), event.getSource(),
                event.getReason(), event.getBeforeJson(), event.getAfterJson(), event.getHashPrev(),
                event.getHashCur(), event.getOccurredAt(), valid, valid ? "OK" : "BROKEN");
    }

    /** 供审计控制器组装断裂响应：把链详情转为可序列化 Map。 */
    public Map<String, Object> brokenPayload(Long issueId, AuditViews.ChainCheck chain) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("issueId", issueId);
        payload.put("broken", true);
        payload.put("brokenSeqNo", chain.brokenSeqNo());
        payload.put("brokenEventId", chain.brokenEventId());
        payload.put("eventCount", chain.eventCount());
        payload.put("tailHash", chain.tailHash());
        payload.put("reason", chain.reason());
        return payload;
    }

    private static String upper(String value) {
        return value == null ? null : value.toUpperCase(Locale.ROOT);
    }
}
