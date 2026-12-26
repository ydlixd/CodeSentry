package com.codesentry.engine.builtin;

import com.codesentry.engine.EngineAdapter;
import com.codesentry.engine.EngineTimeoutException;
import com.codesentry.engine.Finding;
import com.codesentry.engine.FileRef;
import com.codesentry.engine.RuleSpec;
import com.codesentry.engine.ScanContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 内置正则引擎：基于 rule_definition.pattern_json 的正则/关键字/度量规则，对文本文件做轻量静态检查。
 * <p>单文件读取上限 1 MB（可由 ScanContext 覆盖），单引擎超时抛出 {@link EngineTimeoutException}，
 * 非法正则与不受支持的模式自动跳过，保证单条规则问题不影响整次扫描。</p>
 */
@Component
public class BuiltinRegexEngine implements EngineAdapter {

    /** 引擎编码，与 eng_engine.engine_code 对应。 */
    public static final String ENGINE_CODE = "builtin-regex";

    private static final Logger log = LoggerFactory.getLogger(BuiltinRegexEngine.class);

    /** 单次扫描结果上限，防止异常仓库打爆内存。 */
    private static final int MAX_FINDINGS = 100_000;

    @Override
    public String engineCode() {
        return ENGINE_CODE;
    }

    @Override
    public boolean supports(String language) {
        // 文本正则引擎不限定语言，实际生效范围由规则级 language 过滤决定
        return true;
    }

    @Override
    public List<Finding> analyze(ScanContext ctx) {
        if (ctx == null || ctx.getFiles().isEmpty() || ctx.getRules().isEmpty()) {
            return List.of();
        }
        long deadline = System.nanoTime() + ctx.getTimeoutSeconds() * 1_000_000_000L;
        Map<String, RulePattern> patternCache = new HashMap<>();
        Map<String, String> invalidRules = new HashMap<>();
        List<Finding> findings = new ArrayList<>();
        int fileIndex = 0;
        for (FileRef file : ctx.getFiles()) {
            if (System.nanoTime() > deadline) {
                throw new EngineTimeoutException("内置引擎分析超时，已处理文件数：" + fileIndex);
            }
            fileIndex++;
            String content = TextFileReader.read(file.getAbsolutePath(), ctx.getMaxFileSizeKb());
            if (content == null) {
                continue;
            }
            for (RuleSpec rule : ctx.getRules()) {
                if (!rule.matchesLanguage(file.getLanguage())) {
                    continue;
                }
                RulePattern pattern = resolvePattern(rule, patternCache, invalidRules);
                if (pattern == null) {
                    continue;
                }
                for (RulePattern.Hit hit : pattern.scan(content)) {
                    if (findings.size() >= MAX_FINDINGS) {
                        log.warn("内置引擎命中数达到上限 {}，提前结束扫描", MAX_FINDINGS);
                        return findings;
                    }
                    findings.add(toFinding(rule, pattern, file, hit));
                }
            }
        }
        log.debug("内置引擎完成：runId={} 文件数={} 命中数={}", ctx.getRunId(), fileIndex, findings.size());
        return findings;
    }

    /** 解析并缓存规则模式，同一规则在本次扫描内只编译一次。 */
    private RulePattern resolvePattern(RuleSpec rule,
                                       Map<String, RulePattern> cache,
                                       Map<String, String> invalidRules) {
        String key = rule.getRuleId();
        if (cache.containsKey(key)) {
            return cache.get(key);
        }
        if (invalidRules.containsKey(key)) {
            return null;
        }
        RulePattern pattern = RulePattern.parse(rule);
        if (pattern == null) {
            invalidRules.put(key, "unsupported");
            log.debug("跳过不受内置引擎支持的规则：{}", key);
        } else {
            cache.put(key, pattern);
        }
        return pattern;
    }

    /** 归一化 Single 命中：引擎只填基础字段，指纹由执行器统一计算。 */
    private Finding toFinding(RuleSpec rule, RulePattern pattern, FileRef file, RulePattern.Hit hit) {
        Finding finding = new Finding();
        finding.setRuleId(rule.getRuleId());
        finding.setRuleName(rule.getName());
        finding.setSeverity(rule.getSeverity());
        finding.setCategory(rule.getCategory());
        finding.setLanguage(file.getLanguage());
        finding.setFilePath(file.getRelativePath());
        finding.setStartLine(hit.getStartLine());
        finding.setEndLine(hit.getEndLine());
        finding.setSnippet(hit.getSnippet());
        String message = pattern.getMessage();
        finding.setMessage(message == null || message.isBlank()
                ? rule.getName() + " 命中"
                : message);
        finding.setSuggestion(rule.getRemediation());
        return finding;
    }
}
