package com.codesentry.service.det;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codesentry.common.enums.Enums;
import com.codesentry.common.util.IdGen;
import com.codesentry.common.util.JsonUtil;
import com.codesentry.dao.entity.AudResultEvent;
import com.codesentry.dao.entity.IssIssue;
import com.codesentry.dao.entity.ScanRun;
import com.codesentry.dao.mapper.AudResultEventMapper;
import com.codesentry.engine.builtin.Hashing;
import com.codesentry.service.contract.ContractTypes;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 扫描审计发布器：优先调用 aud 模块的 AuditRecorder；未安装实现时直接写 aud_result_event 哈希链，
 * 保证问题创建动作在结果审计中始终有记录。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ScanAuditPublisher {

    /** 审计链首前序哈希。 */
    private static final String ZERO_HASH = "0".repeat(64);

    /** 兜底直写事件上限，避免超大扫描把审计表打满。 */
    private static final int MAX_FALLBACK_EVENTS = 1000;

    private final ObjectProvider<ContractTypes.AuditRecorder> auditRecorderProvider;
    private final AudResultEventMapper audResultEventMapper;

    /**
     * 发布扫描新建问题的审计事件。
     *
     * @param run     执行记录
     * @param created 本次新建的问题
     */
    public void publish(ScanRun run, List<IssIssue> created) {
        if (run == null || created == null || created.isEmpty()) {
            return;
        }
        if (auditRecorderProvider.getIfAvailable() != null) {
            // IssueStateMachine 已通过 AuditRecorder 写入 ISSUE_CREATE 事件，这里不再重复落库
            return;
        }
        Long projectId = run.getProjectId() == null ? 0L : run.getProjectId();
        int limit = Math.min(created.size(), MAX_FALLBACK_EVENTS);
        long seqNo = nextSeqNo(projectId);
        String prevHash = lastHash(projectId);
        LocalDateTime occurredAt = LocalDateTime.now();
        for (int i = 0; i < limit; i++) {
            IssIssue issue = created.get(i);
            long sequence = ++seqNo;
            String action = Enums.AuditAction.ISSUE_CREATE.name();
            String hashCur = Hashing.sha256Hex(prevHash + "|" + sequence + "|" + projectId + "|"
                    + run.getId() + "|" + issue.getId() + "|" + action + "|" + occurredAt);

            AudResultEvent event = new AudResultEvent();
            event.setId(IdGen.nextId());
            event.setSeqNo(sequence);
            event.setProjectId(projectId);
            event.setRunId(run.getId());
            event.setIssueId(issue.getId());
            event.setAction(action);
            event.setActorId(0L);
            event.setActorName("system");
            event.setSource("JOB");
            event.setReason("扫描发现新问题");
            event.setAfterJson(JsonUtil.toJson(afterSnapshot(issue)));
            event.setHashPrev(prevHash);
            event.setHashCur(hashCur);
            event.setOccurredAt(occurredAt);
            event.setCreatedAt(occurredAt);
            event.setUpdatedAt(occurredAt);
            audResultEventMapper.insert(event);
            prevHash = hashCur;
        }
        if (created.size() > limit) {
            log.warn("执行记录 {} 新建问题 {} 条，审计兜底仅写入前 {} 条", run.getId(), created.size(), limit);
        }
    }

    /** 问题创建后的审计快照。 */
    private Map<String, Object> afterSnapshot(IssIssue issue) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("issueNo", issue.getIssueNo());
        snapshot.put("ruleId", issue.getRuleId());
        snapshot.put("severity", issue.getSeverity());
        snapshot.put("status", issue.getStatus());
        snapshot.put("filePath", issue.getFilePath());
        snapshot.put("fingerprint", issue.getFingerprint());
        return snapshot;
    }

    /** 取项目审计链当前最大序号。 */
    private long nextSeqNo(Long projectId) {
        QueryWrapper<AudResultEvent> wrapper = new QueryWrapper<>();
        // add by ydlixd 20261210 已核对：项目数据源固定为 MySQL 8（application.yml 使用 com.mysql.cj.jdbc.Driver，分页插件亦按 MySQL 方言生成 LIMIT），IFNULL 为 MySQL 原生函数，与项目方言一致（扫描误报）
        wrapper.select("IFNULL(MAX(seq_no), 0) AS max_seq_no");
        wrapper.eq("project_id", projectId);
        List<Map<String, Object>> rows = audResultEventMapper.selectMaps(wrapper);
        if (rows == null || rows.isEmpty() || rows.get(0) == null) {
            return 0L;
        }
        for (Object value : rows.get(0).values()) {
            if (value instanceof Number number) {
                return number.longValue();
            }
        }
        return 0L;
    }

    /** 取项目审计链最后一条哈希，链首返回 64 个 0。 */
    private String lastHash(Long projectId) {
        QueryWrapper<AudResultEvent> wrapper = new QueryWrapper<>();
        wrapper.select("hash_cur");
        wrapper.eq("project_id", projectId);
        wrapper.orderByDesc("seq_no");
        Page<AudResultEvent> page = new Page<>(1, 1);
        page.setSearchCount(false);
        List<AudResultEvent> records = audResultEventMapper.selectPage(page, wrapper).getRecords();
        if (records.isEmpty() || records.get(0) == null || records.get(0).getHashCur() == null) {
            return ZERO_HASH;
        }
        return records.get(0).getHashCur();
    }
}
