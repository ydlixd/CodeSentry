package com.codesentry.service.det;

import com.codesentry.common.enums.Enums;
import com.codesentry.engine.Finding;
import com.codesentry.engine.builtin.Hashing;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;

/**
 * 结果归一化：统一路径与片段，计算指纹与 SimHash，并按 fingerprint 去重，同一位置只保留一条问题。
 * <p>指纹算法：SHA-256(ruleId|相对路径|命中上下文)，满足跨次扫描稳定识别。</p>
 */
@Service
public class ResultNormalizer {

    /** 代码片段最大长度，与 iss_issue.code_snippet 约束一致。 */
    private static final int MAX_SNIPPET_LENGTH = 2000;

    /**
     * 归一化并去重。
     *
     * @param rawFindings 引擎原始命中
     * @return 去重后的命中列表，保持首次出现顺序
     */
    public List<Finding> normalize(List<Finding> rawFindings) {
        if (rawFindings == null || rawFindings.isEmpty()) {
            return List.of();
        }
        Map<String, Finding> unique = new LinkedHashMap<>();
        // 同一规则在同一文件同一行的命中只保留一条：Semgrep 与内置引擎并行时会产生重复
        Set<String> seenPositions = new HashSet<>();
        for (Finding finding : rawFindings) {
            if (finding == null || isBlank(finding.getRuleId()) || isBlank(finding.getFilePath())) {
                continue;
            }
            String path = normalizePath(finding.getFilePath());
            String positionKey = finding.getRuleId() + "|" + path + "|" + Math.max(1, finding.getStartLine());
            if (!seenPositions.add(positionKey)) {
                continue;
            }
            String context = normalizeContext(finding.getSnippet());
            String fingerprint = Hashing.sha256Hex(finding.getRuleId() + "|" + path + "|" + context);
            finding.setFingerprint(fingerprint);
            finding.setFilePath(path);
            finding.setContextSimhash(Hashing.simhash64(context));
            finding.setSeverity(normalizeSeverity(finding.getSeverity()));
            finding.setCategory(normalizeCategory(finding.getCategory()));
            finding.setStartLine(Math.max(1, finding.getStartLine()));
            if (finding.getEndLine() < finding.getStartLine()) {
                finding.setEndLine(finding.getStartLine());
            }
            finding.setSnippet(truncateSnippet(finding.getSnippet()));
            unique.putIfAbsent(fingerprint, finding);
        }
        return new ArrayList<>(unique.values());
    }

    /**
     * 归一化命中上下文：折叠空白、去首尾空白，保证同一代码片段跨次扫描得到相同指纹。
     */
    public static String normalizeContext(String snippet) {
        if (snippet == null) {
            return "";
        }
        return snippet.replaceAll("\\s+", " ").trim();
    }

    /** 路径统一为 / 分隔并去除前导 ./ 与 /。 */
    public static String normalizePath(String path) {
        if (path == null) {
            return "";
        }
        String normalized = path.trim().replace('\\', '/');
        while (normalized.startsWith("./")) {
            normalized = normalized.substring(2);
        }
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        return normalized;
    }

    /** 等级归一化，非法值降级为 INFO。 */
    private String normalizeSeverity(String severity) {
        if (severity == null || !Enums.Severity.valid(severity)) {
            return Enums.Severity.INFO.name();
        }
        return severity.trim().toUpperCase(Locale.ROOT);
    }

    /** 维度归一化，非法值降级为 QUALITY。 */
    private String normalizeCategory(String category) {
        if (category == null) {
            return Enums.Category.QUALITY.name();
        }
        String upper = category.trim().toUpperCase(Locale.ROOT);
        for (Enums.Category item : Enums.Category.values()) {
            if (item.name().equals(upper)) {
                return upper;
            }
        }
        return Enums.Category.QUALITY.name();
    }

    /** 代码片段裁剪到 2000 字符。 */
    private String truncateSnippet(String snippet) {
        if (snippet == null) {
            return null;
        }
        String text = snippet.strip();
        return text.length() > MAX_SNIPPET_LENGTH ? text.substring(0, MAX_SNIPPET_LENGTH) : text;
    }

    /** 空值判断。 */
    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
