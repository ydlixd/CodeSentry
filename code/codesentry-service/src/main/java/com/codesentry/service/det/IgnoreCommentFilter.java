package com.codesentry.service.det;

import com.codesentry.engine.Finding;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 源码级忽略注释过滤：按行注释中的指令丢弃对应命中。
 *
 * <p>支持两种写法（对 Java / JS / TS / Vue / Python / Go 等通用）：</p>
 * <pre>
 *   String sample = "getRuntime().exec(";  // codesentry:ignore CS-JAVA-CMDI-004
 *   // codesentry:ignore-next-line CS-JAVA-SQLI-001
 *   String sql = "select * from t where id = " + id;
 *   // codesentry:ignore  （不带规则 ID 表示忽略本行以内所有命中）
 * </pre>
 *
 * <p>用途：规则库、测试夹具、示例代码里必然出现危险 API 的字符串字面量，
 * 这类"样例数据"不应被当成真实缺陷；显式注释比全局排除路径更精确，也便于评审追溯。</p>
 */
@Component
@Slf4j
public class IgnoreCommentFilter {

    /** 指令前缀。 */
    private static final String MARK = "codesentry:ignore";

    /** 单文件最大读取字节，超过则跳过忽略分析（大文件不阻塞扫描）。 */
    private static final long MAX_READ_BYTES = 2 * 1024 * 1024;

    /**
     * 过滤命中：丢弃被忽略注释覆盖的条目。
     *
     * @param findings 原始命中
     * @param workspace 扫描根目录
     * @return 过滤后的命中
     */
    public List<Finding> filter(List<Finding> findings, Path workspace) {
        if (findings == null || findings.isEmpty() || workspace == null) {
            return findings == null ? List.of() : findings;
        }
        Map<String, Set<Integer>> ignoredByFile = new HashMap<>();
        List<Finding> kept = new ArrayList<>(findings.size());
        int dropped = 0;
        for (Finding finding : findings) {
            String path = finding.getFilePath();
            if (path == null || path.isBlank()) {
                kept.add(finding);
                continue;
            }
            Set<Integer> ignored = ignoredByFile.computeIfAbsent(path,
                    key -> parseIgnores(workspace.resolve(key)));
            if (matches(ignored, finding)) {
                dropped++;
                continue;
            }
            kept.add(finding);
        }
        if (dropped > 0) {
            log.info("忽略注释过滤：丢弃 {} 条命中（原始 {} 条，保留 {} 条）",
                    dropped, findings.size(), kept.size());
        }
        return kept;
    }

    /** 解析文件中的忽略指令，返回被忽略的行号集合。 */
    private Set<Integer> parseIgnores(Path file) {
        Set<Integer> lines = new HashSet<>();
        try {
            if (!Files.isRegularFile(file) || Files.size(file) > MAX_READ_BYTES) {
                return lines;
            }
            List<String> content = Files.readAllLines(file, StandardCharsets.UTF_8);
            for (int i = 0; i < content.size(); i++) {
                int lineNo = i + 1;
                String text = content.get(i);
                int mark = text.indexOf(MARK);
                if (mark < 0) {
                    continue;
                }
                String rest = text.substring(mark + MARK.length()).trim().toLowerCase(Locale.ROOT);
                if (rest.startsWith("-next-line") || rest.startsWith("next-line")) {
                    lines.add(lineNo + 1);
                } else {
                    // 同行忽略；无规则 ID 时也忽略紧邻的下一行（常见于长表达式换行）
                    lines.add(lineNo);
                    lines.add(lineNo + 1);
                }
            }
        } catch (IOException e) {
            log.debug("读取 {} 解析忽略注释失败：{}", file, e.getMessage());
        }
        return lines;
    }

    /** 判断某条命中是否落在忽略行上。 */
    private boolean matches(Set<Integer> ignored, Finding finding) {
        if (ignored.isEmpty()) {
            return false;
        }
        int start = finding.getStartLine() <= 0 ? 1 : finding.getStartLine();
        int end = Math.max(start, finding.getEndLine());
        for (int line = start; line <= end; line++) {
            if (ignored.contains(line)) {
                return true;
            }
        }
        return false;
    }
}
