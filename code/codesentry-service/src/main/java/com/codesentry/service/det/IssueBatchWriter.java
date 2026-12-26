package com.codesentry.service.det;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.codesentry.common.enums.Enums;
import com.codesentry.common.util.IdGen;
import com.codesentry.dao.entity.IssDataflowRef;
import com.codesentry.dao.entity.IssIssue;
import com.codesentry.dao.entity.ScanRun;
import com.codesentry.dao.mapper.IssDataflowRefMapper;
import com.codesentry.dao.mapper.IssIssueMapper;
import com.codesentry.engine.Finding;
import com.codesentry.engine.builtin.Hashing;
import com.codesentry.service.iss.IssueStateMachine;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 问题批量写入器：按 fingerprint 判断新增或复现，新增写 iss_issue 与 CREATE 事件，复现则更新最近命中信息。
 * <p>复现时更新 last_run_id、last_found_at 并以 retest_count 自增记录累计出现次数，不新增问题行。</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class IssueBatchWriter {

    /** 每批查询指纹数量，避免 IN 列表过长。 */
    private static final int QUERY_CHUNK = 500;

    // add by ydlixd 20261210 已核对：DATE_FORMAT 是 Java DateTimeFormatter 常量，仅用于生成问题编号，不参与 SQL，与数据库方言无关（扫描误报）
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final IssIssueMapper issueMapper;
    private final IssDataflowRefMapper dataflowRefMapper;
    private final IssueStateMachine stateMachine;

    /**
     * 写入本次扫描命中结果。
     *
     * @param run      执行记录
     * @param findings 已归一化去重的命中
     */
    @Transactional(rollbackFor = Exception.class)
    public WriteResult write(ScanRun run, List<Finding> findings) {
        if (findings == null || findings.isEmpty()) {
            return new WriteResult(List.of(), 0);
        }
        List<String> fingerprints = new ArrayList<>(findings.size());
        for (Finding finding : findings) {
            fingerprints.add(finding.getFingerprint());
        }
        Map<String, IssIssue> existing = queryExisting(run.getProjectId(), fingerprints);
        LocalDateTime now = LocalDateTime.now();
        List<IssIssue> created = new ArrayList<>();
        int updated = 0;
        for (Finding finding : findings) {
            IssIssue old = existing.get(finding.getFingerprint());
            if (old != null) {
                IssIssue patch = new IssIssue();
                patch.setId(old.getId());
                patch.setLastRunId(run.getId());
                patch.setLastFoundAt(now);
                patch.setRetestCount((old.getRetestCount() == null ? 0 : old.getRetestCount()) + 1);
                issueMapper.updateById(patch);
                updated++;
                continue;
            }
            IssIssue issue = buildIssue(run, finding, now);
            issueMapper.insert(issue);
            created.add(issue);
            stateMachine.recordCreate(issue, 0L);
            saveDataflowRefs(run, issue);
        }
        log.debug("执行记录 {} 写入问题：新增 {}，复现 {}", run.getId(), created.size(), updated);
        return new WriteResult(created, updated);
    }


    /** 记录数据流符号引用：供增量扫描按符号反向扩散到相关文件。 */
    private void saveDataflowRefs(ScanRun run, IssIssue issue) {
        String symbols = issue.getDataflowSymbols();
        if (symbols == null || symbols.isBlank()) {
            return;
        }
        int saved = 0;
        for (String symbol : symbols.split(",")) {
            String value = symbol.trim();
            if (value.isEmpty() || saved >= 20) {
                continue;
            }
            IssDataflowRef ref = new IssDataflowRef();
            ref.setId(IdGen.nextId());
            ref.setProjectId(issue.getProjectId());
            ref.setIssueId(issue.getId());
            ref.setRunId(run.getId());
            ref.setSymbol(value);
            ref.setFilePath(issue.getFilePath());
            dataflowRefMapper.insert(ref);
            saved++;
        }
    }

    /** 分批查询项目内已存在的同指纹问题。 */
    private Map<String, IssIssue> queryExisting(Long projectId, List<String> fingerprints) {
        Map<String, IssIssue> result = new HashMap<>();
        if (projectId == null || fingerprints.isEmpty()) {
            return result;
        }
        for (int i = 0; i < fingerprints.size(); i += QUERY_CHUNK) {
            List<String> chunk = fingerprints.subList(i, Math.min(i + QUERY_CHUNK, fingerprints.size()));
            List<IssIssue> list = issueMapper.selectList(new LambdaQueryWrapper<IssIssue>()
                    .eq(IssIssue::getProjectId, projectId)
                    .in(IssIssue::getFingerprint, chunk));
            for (IssIssue issue : list) {
                result.putIfAbsent(issue.getFingerprint(), issue);
            }
        }
        return result;
    }

    /** 由命中结果构造问题实体。 */
    private IssIssue buildIssue(ScanRun run, Finding finding, LocalDateTime now) {
        IssIssue issue = new IssIssue();
        long id = IdGen.nextId();
        issue.setId(id);
        issue.setIssueNo("I" + LocalDate.now().format(DATE_FORMAT)
                + String.format("%06d", Math.abs(id % 1_000_000)));
        issue.setFingerprint(finding.getFingerprint());
        issue.setOccurrenceHash(Hashing.sha256Hex(ResultNormalizer.normalizeContext(finding.getSnippet())));
        issue.setRunId(run.getId());
        issue.setLastRunId(run.getId());
        issue.setProjectId(run.getProjectId());
        issue.setRepoId(run.getRepoId() == null ? 0L : run.getRepoId());
        issue.setRuleId(finding.getRuleId());
        issue.setRuleName(finding.getRuleName() == null ? finding.getRuleId() : finding.getRuleName());
        issue.setSeverity(finding.getSeverity());
        issue.setCategory(finding.getCategory());
        issue.setLanguage(finding.getLanguage());
        issue.setFilePath(finding.getFilePath());
        issue.setLineStart(finding.getStartLine());
        issue.setLineEnd(finding.getEndLine());
        issue.setCodeSnippet(finding.getSnippet());
        issue.setContextSimhash(finding.getContextSimhash() == null ? 0L : finding.getContextSimhash());
        issue.setDataflowJson(finding.getDataflowJson());
        issue.setDataflowSymbols(finding.getDataflowSymbols());
        issue.setIsBaseline(0);
        issue.setStatus(Enums.IssueStatus.OPEN.name());
        issue.setFirstFoundAt(now);
        issue.setLastFoundAt(now);
        issue.setRetestCount(0);
        issue.setCreatedAt(now);
        issue.setUpdatedAt(now);
        return issue;
    }

    /** 写入结果：新增问题列表与复现条数。 */
    @Getter
    public static class WriteResult {

        /** 本次新增的问题，用于后续审计事件。 */
        private final List<IssIssue> created;

        /** 复现（已存在问题）条数。 */
        private final int updated;

        public WriteResult(List<IssIssue> created, int updated) {
            this.created = created;
            this.updated = updated;
        }
    }
}
