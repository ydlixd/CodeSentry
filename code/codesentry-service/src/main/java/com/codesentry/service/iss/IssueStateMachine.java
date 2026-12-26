package com.codesentry.service.iss;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.codesentry.common.enums.Enums;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.util.IdGen;
import com.codesentry.common.util.JsonUtil;
import com.codesentry.dao.entity.IssIssue;
import com.codesentry.dao.entity.IssIssueEvent;
import com.codesentry.dao.mapper.IssIssueEventMapper;
import com.codesentry.service.contract.ContractTypes;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 问题状态机：集中定义合法流转，统一写 iss_issue_event 并转发 AuditRecorder，禁止业务代码直接改状态。
 * <p>合法流转：OPEN→FIXED/FALSE_POSITIVE/WAIVED，FIXED→CLOSED/REOPENED，REOPENED→FIXED/FALSE_POSITIVE/WAIVED，
 * CLOSED/FALSE_POSITIVE/WAIVED→REOPENED；其余流转抛 CS-ISS-5002。</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class IssueStateMachine {

    /** 状态流转白名单，key 为来源状态，value 为允许的目标状态。 */
    private static final Map<String, Set<String>> ALLOWED = buildAllowed();

    private final IssIssueEventMapper issueEventMapper;

    /** 审计记录器可选注入：aud 模块未就绪时不影响问题闭环主流程。 */
    private final ObjectProvider<ContractTypes.AuditRecorder> auditRecorderProvider;

    /** 判断来源状态能否流转到目标状态。 */
    public boolean canTransit(String from, String to) {
        if (from == null || to == null) {
            return false;
        }
        return ALLOWED.getOrDefault(from, Set.of()).contains(to);
    }

    /** 断言流转合法，非法时抛 CS-ISS-5002。 */
    public void assertTransition(String from, String to) {
        if (!canTransit(from, to)) {
            throw BizException.of(ErrorCodes.ISS_ILLEGAL_TRANSITION,
                    "非法状态流转：" + from + " → " + to);
        }
    }

    /** 返回当前状态允许流转的目标状态集合，供前端渲染操作按钮。 */
    public Set<String> allowedTargets(String status) {
        return new LinkedHashSet<>(ALLOWED.getOrDefault(status, Set.of()));
    }

    /**
     * 执行状态流转：校验 → 改状态 → 写事件 → 写审计，调用方负责持久化 issue 行。
     *
     * @param issue      问题实体（方法内修改 status）
     * @param target     目标状态
     * @param eventType  事件类型，如 MARK_FIXED
     * @param action     审计动作
     * @param operatorId 操作人
     * @param remark     备注
     * @param payload    扩展载荷，可为 null
     */
    public IssIssueEvent transit(IssIssue issue,
                                 Enums.IssueStatus target,
                                 String eventType,
                                 Enums.AuditAction action,
                                 Long operatorId,
                                 String remark,
                                 Object payload) {
        String from = issue.getStatus();
        assertTransition(from, target.name());
        issue.setStatus(target.name());
        IssIssueEvent event = buildEvent(issue.getId(), eventType, from, target.name(), operatorId, remark, payload);
        issueEventMapper.insert(event);
        audit(issue, action, remark, Map.of("status", from), Map.of("status", target.name()));
        return event;
    }

    /** 记录不改状态的事件（指派、豁免申请、复测申请等）。 */
    public IssIssueEvent recordEvent(IssIssue issue,
                                     String eventType,
                                     Enums.AuditAction action,
                                     String remark,
                                     Object payload,
                                     Long operatorId) {
        String status = issue.getStatus();
        IssIssueEvent event = buildEvent(issue.getId(), eventType, status, status, operatorId, remark, payload);
        issueEventMapper.insert(event);
        if (action != null) {
            audit(issue, action, remark, Map.of("status", status), Map.of("status", status));
        }
        return event;
    }

    /** 扫描新建问题时写 CREATE 事件，并触发 ISSUE_CREATE 审计。 */
    public IssIssueEvent recordCreate(IssIssue issue, Long operatorId) {
        IssIssueEvent event = buildEvent(issue.getId(), "CREATE", null, issue.getStatus(),
                operatorId, "扫描发现新问题", Map.of("ruleId", issue.getRuleId(),
                        "severity", issue.getSeverity(), "filePath", issue.getFilePath()));
        issueEventMapper.insert(event);
        audit(issue, Enums.AuditAction.ISSUE_CREATE, "扫描发现新问题", null, issue);
        return event;
    }

    /** 统计某问题的状态变更事件数。 */
    public long countByIssue(Long issueId) {
        return issueEventMapper.selectCount(new LambdaQueryWrapper<IssIssueEvent>()
                .eq(IssIssueEvent::getIssueId, issueId));
    }

    /** 构造事件实体。 */
    private IssIssueEvent buildEvent(Long issueId, String eventType, String fromStatus, String toStatus,
                                     Long operatorId, String remark, Object payload) {
        IssIssueEvent event = new IssIssueEvent();
        event.setId(IdGen.nextId());
        event.setIssueId(issueId);
        event.setEventType(eventType);
        event.setFromStatus(fromStatus);
        event.setToStatus(toStatus);
        event.setOperatorId(operatorId == null ? 0L : operatorId);
        event.setRemark(truncate(remark, 1000));
        event.setPayloadJson(payload == null ? null : JsonUtil.toJson(payload));
        event.setCreatedAt(LocalDateTime.now());
        return event;
    }

    /** 按字段长度裁剪文本，避免超长备注写库失败。 */
    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() > maxLength ? value.substring(0, maxLength) : value;
    }

    /** 调用审计记录器，未安装实现时仅记录调试日志。 */
    private void audit(IssIssue issue, Enums.AuditAction action, String reason, Object before, Object after) {
        if (action == null) {
            return;
        }
        ContractTypes.AuditRecorder recorder = auditRecorderProvider.getIfAvailable();
        if (recorder == null) {
            log.debug("审计记录器未安装，跳过问题 {} 的 {} 审计", issue.getId(), action);
            return;
        }
        try {
            recorder.record(issue.getProjectId(),
                    issue.getLastRunId() == null ? issue.getRunId() : issue.getLastRunId(),
                    issue.getId(), action, reason, before, after);
        } catch (RuntimeException e) {
            // 审计失败不阻断业务闭环，但必须留痕
            log.warn("问题 {} 的 {} 审计写入失败：{}", issue.getId(), action, e.getMessage());
        }
    }

    /** 构建状态流转白名单。 */
    private static Map<String, Set<String>> buildAllowed() {
        Map<String, Set<String>> allowed = new HashMap<>();
        allowed.put(Enums.IssueStatus.OPEN.name(),
                Set.of(Enums.IssueStatus.FIXED.name(), Enums.IssueStatus.FALSE_POSITIVE.name(),
                        Enums.IssueStatus.WAIVED.name()));
        allowed.put(Enums.IssueStatus.FIXED.name(),
                Set.of(Enums.IssueStatus.CLOSED.name(), Enums.IssueStatus.REOPENED.name()));
        allowed.put(Enums.IssueStatus.REOPENED.name(),
                Set.of(Enums.IssueStatus.FIXED.name(), Enums.IssueStatus.FALSE_POSITIVE.name(),
                        Enums.IssueStatus.WAIVED.name()));
        allowed.put(Enums.IssueStatus.CLOSED.name(),
                Set.of(Enums.IssueStatus.REOPENED.name()));
        allowed.put(Enums.IssueStatus.FALSE_POSITIVE.name(),
                Set.of(Enums.IssueStatus.REOPENED.name()));
        allowed.put(Enums.IssueStatus.WAIVED.name(),
                Set.of(Enums.IssueStatus.REOPENED.name()));
        return Map.copyOf(allowed);
    }

    /** 问题事件简要快照，供审计备注复用。 */
    public static Map<String, Object> statusSnapshot(String status, Map<String, Object> extra) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("status", status);
        if (extra != null) {
            snapshot.putAll(extra);
        }
        return snapshot;
    }

    /** 判断状态是否属于终态（关闭/误报/豁免）。 */
    public static boolean isFinalStatus(String status) {
        return List.of(Enums.IssueStatus.CLOSED.name(), Enums.IssueStatus.FALSE_POSITIVE.name(),
                Enums.IssueStatus.WAIVED.name()).contains(status);
    }
}
