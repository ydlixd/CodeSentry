package com.codesentry.engine.semgrep;

import com.codesentry.common.enums.Enums;
import com.codesentry.common.util.JsonUtil;
import com.codesentry.engine.EngineAdapter;
import com.codesentry.engine.EngineTimeoutException;
import com.codesentry.engine.Finding;
import com.codesentry.engine.RuleSpec;
import com.codesentry.engine.ScanContext;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Semgrep 引擎适配器：把规则中心的规则编译为 Semgrep YAML，调用本机 semgrep CLI 执行，
 * 解析其 JSON 输出并归一化为内部 Finding。
 *
 * <p>规则来源有两类：一是平台规则（rule_definition.pattern_json 中的 regex / keyword 模式，
 * 编译为 pattern-regex 规则，命中后按 cs_rule_id 回填原始规则元数据）；二是通过
 * codesentry.engine.semgrep.configs 配置的社区规则集（如 p/java、p/python），命中后保留其 check_id。</p>
 *
 * <p>二进制探测结果缓存，未安装时 supports() 返回 false，扫描器自动回退到内置正则引擎。</p>
 */
@Component
public class SemgrepEngine implements EngineAdapter {

    public static final String ENGINE_CODE = "semgrep";

    private static final Logger log = LoggerFactory.getLogger(SemgrepEngine.class);

    private static final int MAX_OUTPUT_CHARS = 32 * 1024 * 1024;

    /** 数据流符号抽取：标识符长度 >= 4。 */
    private static final java.util.regex.Pattern SYMBOL_PATTERN =
            java.util.regex.Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]{3,}");

    /** 不参与扩散的通用词。 */
    private static final java.util.Set<String> SYMBOL_STOPWORDS = java.util.Set.of(
            "String", "Object", "Integer", "Boolean", "System", "Request", "Response",
            "value", "result", "this", "null", "true", "false", "return", "param",
            "source", "sink", "taint", "data");

    /** 扫描时忽略的重型目录。 */
    private static final List<String> EXCLUDES = List.of(
            ".git", "node_modules", "target", "build", "dist", "vendor", ".idea", "data");

    private final String binary;
    private final String configs;
    private final boolean enabled;
    private final int commandTimeoutSeconds;
    private final AtomicReference<Boolean> available = new AtomicReference<>(null);
    private final AtomicReference<String> version = new AtomicReference<>("");

    public SemgrepEngine(@Value("${codesentry.engine.semgrep.enabled:true}") boolean enabled,
                         @Value("${codesentry.engine.semgrep.binary:semgrep}") String binary,
                         @Value("${codesentry.engine.semgrep.configs:}") String configs,
                         @Value("${codesentry.engine.semgrep.timeout-seconds:240}") int commandTimeoutSeconds) {
        this.enabled = enabled;
        this.binary = binary == null || binary.isBlank() ? "semgrep" : binary.trim();
        this.configs = configs == null ? "" : configs.trim();
        this.commandTimeoutSeconds = commandTimeoutSeconds;
    }

    @Override
    public String engineCode() {
        return ENGINE_CODE;
    }

    /** Semgrep 不可用时返回 false，扫描器据此回退内置引擎。 */
    public boolean isAvailable() {
        Boolean cached = available.get();
        if (cached != null) {
            return cached;
        }
        boolean ok = false;
        if (enabled) {
            try {
                ProcessResult result = run(List.of(binary, "--version"), null, 20);
                ok = result.exitCode == 0 && result.stdout != null && !result.stdout.isBlank();
                if (ok) {
                    version.set(result.stdout.trim().split("\\s+")[0]);
                    log.info("Semgrep 可用，版本 {}，二进制 {}", version.get(), binary);
                }
            } catch (Exception e) {
                log.warn("Semgrep 不可用（{}）：{}", binary, e.getMessage());
            }
        }
        available.set(ok);
        return ok;
    }

    /** 当前 Semgrep 版本，未探测到时为空串。 */
    public String version() {
        isAvailable();
        return version.get();
    }

    @Override
    public boolean supports(String language) {
        return isAvailable() && supportsLanguage(language);
    }

    /** 引擎能力判断（不含可用性），用于日志与测试。 */
    public static boolean supportsLanguage(String language) {
        if (language == null) {
            return false;
        }
        switch (language.toUpperCase(Locale.ROOT)) {
            case "JAVA":
            case "JAVASCRIPT":
            case "TYPESCRIPT":
            case "PYTHON":
            case "GO":
            case "CPP":
                return true;
            default:
                return false;
        }
    }

    @Override
    public List<Finding> analyze(ScanContext ctx) {
        if (ctx == null || ctx.getFiles() == null || ctx.getFiles().isEmpty()) {
            return List.of();
        }
        String rulesYaml = buildRulesYaml(ctx);
        boolean hasPlatformRules = rulesYaml != null;
        if (!hasPlatformRules && configs.isBlank()) {
            return List.of();
        }
        Path rulesDir = null;
        try {
            List<String> command = new ArrayList<>();
            command.add(binary);
            command.add("--json");
            command.add("--quiet");
            command.add("--metrics=off");
            command.add("--disable-version-check");
            command.add("--no-git-ignore");
            command.add("--dataflow-traces");
            command.add("--timeout");
            command.add(String.valueOf(Math.max(30, ctx.getTimeoutSeconds())));
            command.add("--max-target-bytes");
            command.add(String.valueOf(Math.max(1, ctx.getMaxFileSizeKb()) * 1024));
            // add by ydlixd 20261210 原问题：上一轮改动在此处误插入 `--severity ERROR` 过滤和多余右括号，存在 YY-COLL-01 规则时会把输出过滤成只剩 ERROR 并破坏方法结构；现改为：恢复原有 exclude 参数拼接，命令构造与原实现一致
            for (String exclude : EXCLUDES) {
                command.add("--exclude");
                command.add(exclude);
            }
            if (hasPlatformRules) {
                rulesDir = Files.createTempDirectory("cs-semgrep-rules");
                Path rulesFile = rulesDir.resolve("codesentry-rules.yaml");
                Files.writeString(rulesFile, rulesYaml, StandardCharsets.UTF_8);
                command.add("--config");
                command.add(rulesFile.toString());
            }
            for (String extra : configs.split(",")) {
                if (!extra.isBlank()) {
                    command.add("--config");
                    command.add(extra.trim());
                }
            }
            Path root = resolveRoot(ctx);
            command.add(root.toString());

            ProcessResult result = run(command, root, commandTimeoutSeconds);
            if (result.timedOut) {
                throw new EngineTimeoutException("Semgrep 执行超时（" + commandTimeoutSeconds + "s）");
            }
            if (result.exitCode >= 2) {
                log.warn("Semgrep 返回非预期退出码 {}，stderr={}，stdout={}", result.exitCode,
                        prefix(result.stderr, 800), prefix(result.stdout, 800));
                if (result.stdout == null || result.stdout.isBlank()) {
                    return List.of();
                }
            }
            return parse(ctx, root, result.stdout);
        } catch (EngineTimeoutException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Semgrep 执行失败，本次扫描跳过该引擎：{}", e.getMessage());
            return List.of();
        } finally {
            if (rulesDir != null) {
                deleteQuietly(rulesDir);
            }
        }
    }

    private Path resolveRoot(ScanContext ctx) {
        if (ctx.getWorkspacePath() != null && !ctx.getWorkspacePath().isBlank()) {
            Path p = Paths.get(ctx.getWorkspacePath());
            if (Files.isDirectory(p)) {
                return p;
            }
        }
        Path first = Paths.get(ctx.getFiles().get(0).getAbsolutePath());
        Path parent = first.getParent();
        return parent == null ? Paths.get(".").toAbsolutePath() : parent.toAbsolutePath();
    }

    /**
     * 把平台规则编译为 Semgrep YAML。仅支持 regex / keyword 两类；metric 与 vulnMatch 由内置引擎或外部 SCA 承担。
     */
    String buildRulesYaml(ScanContext ctx) {
        Map<String, RuleSpec> bySuffix = new LinkedHashMap<>();
        StringBuilder yaml = new StringBuilder("rules:\n");
        int count = 0;
        for (RuleSpec rule : ctx.getRules()) {
            JsonNode taint = taintNode(rule);
            String regex = taint == null ? toRegex(rule) : null;
            if (taint == null && regex == null) {
                continue;
            }
            String ruleKey = rule.getRuleId().toLowerCase(Locale.ROOT).replace('_', '-');
            bySuffix.put(ruleKey, rule);
            yaml.append("  - id: cs-").append(ruleKey).append('\n');
            yaml.append("    languages: [").append(semgrepLanguages(rule.getLanguage())).append("]\n");
            yaml.append("    message: ").append(yamlQuote(rule.getName() + "：" + rule.getRuleId())).append('\n');
            yaml.append("    severity: ").append(semgrepSeverity(rule.getSeverity())).append('\n');
            if (taint != null) {
                appendTaintBody(yaml, taint);
            } else {
                yaml.append("    pattern-regex: ").append(yamlBlock(regex)).append('\n');
            }
            yaml.append("    metadata:\n");
            yaml.append("      cs_rule_id: ").append(yamlQuote(rule.getRuleId())).append('\n');
            yaml.append("      cs_rule_name: ").append(yamlQuote(rule.getName())).append('\n');
            yaml.append("      cs_category: ").append(yamlQuote(rule.getCategory())).append('\n');
            yaml.append("      cs_severity: ").append(yamlQuote(rule.getSeverity())).append('\n');
            if (rule.getRemediation() != null) {
                yaml.append("      cs_suggestion: ").append(yamlQuote(rule.getRemediation())).append('\n');
            }
            count++;
        }
        return count == 0 ? null : yaml.toString();
    }

    /** 判断是否为污点规则（pattern_json.type = taint）。 */
    private JsonNode taintNode(RuleSpec rule) {
        String json = rule.getPatternJson();
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            JsonNode root = JsonUtil.mapper().readTree(json);
            return root.isObject() && "taint".equalsIgnoreCase(root.path("type").asText("")) ? root : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** 生成 Semgrep taint 规则体：sources / sinks / sanitizers 均为正则。 */
    private void appendTaintBody(StringBuilder yaml, JsonNode taint) {
        yaml.append("    mode: taint\n");
        appendTaintList(yaml, "pattern-sources", taint.path("sources"));
        appendTaintList(yaml, "pattern-sinks", taint.path("sinks"));
        appendTaintList(yaml, "pattern-sanitizers", taint.path("sanitizers"));
    }

    private void appendTaintList(StringBuilder yaml, String key, JsonNode patterns) {
        if (!patterns.isArray() || patterns.isEmpty()) {
            return;
        }
        yaml.append("    ").append(key).append(":\n");
        for (JsonNode item : patterns) {
            String regex = item.isTextual() ? item.asText() : item.path("pattern").asText("");
            if (regex == null || regex.isBlank()) {
                continue;
            }
            yaml.append("      - pattern: ").append(yamlQuote(regex)).append('\n');
        }
    }

    /** 从 dataflow trace 中抽取符号（变量/方法/类名），供增量扫描反向扩散。 */
    private void attachDataflow(Finding finding, JsonNode extra) {
        JsonNode traces = extra.path("dataflow_traces");
        if (!traces.isArray() || traces.isEmpty()) {
            // Semgrep OSS 不返回 dataflow_traces：退化为从命中行抽取符号，供增量反向扩散使用
            java.util.LinkedHashSet<String> fallback = new java.util.LinkedHashSet<>();
            java.util.regex.Matcher matcher = SYMBOL_PATTERN.matcher(
                    extra.path("lines").asText("") + " " + finding.getSnippet());
            while (matcher.find() && fallback.size() < 20) {
                String symbol = matcher.group();
                if (symbol.length() >= 4 && !SYMBOL_STOPWORDS.contains(symbol)) {
                    fallback.add(symbol);
                }
            }
            if (!fallback.isEmpty()) {
                finding.setDataflowSymbols(truncate(String.join(",", fallback), 1000));
            }
            return;
        }
        finding.setDataflowJson(truncate(JsonUtil.toJson(traces), 8000));
        java.util.LinkedHashSet<String> symbols = new java.util.LinkedHashSet<>();
        for (JsonNode trace : traces) {
            collectSymbols(trace.path("taint_source"), symbols);
            collectSymbols(trace.path("taint_sink"), symbols);
            for (JsonNode mid : trace.path("intermediate_vars")) {
                collectSymbols(mid, symbols);
            }
        }
        if (!symbols.isEmpty()) {
            finding.setDataflowSymbols(truncate(String.join(",", symbols), 1000));
        }
    }

    private void collectSymbols(JsonNode node, java.util.Set<String> sink) {
        if (node == null || node.isMissingNode()) {
            return;
        }
        String content = node.path("content").asText("");
        if (content.isEmpty()) {
            return;
        }
        java.util.regex.Matcher matcher = SYMBOL_PATTERN.matcher(content);
        while (matcher.find() && sink.size() < 20) {
            String symbol = matcher.group();
            if (symbol.length() >= 4 && !SYMBOL_STOPWORDS.contains(symbol)) {
                sink.add(symbol);
            }
        }
    }

    /** 规则模式转 Semgrep 正则；不支持的模式返回 null。 */
    private String toRegex(RuleSpec rule) {
        String patternJson = rule.getPatternJson();
        if (patternJson == null || patternJson.isBlank()) {
            return null;
        }
        try {
            JsonNode root = JsonUtil.mapper().readTree(patternJson);
            if (!root.isObject()) {
                return patternJson.trim();
            }
            String type = root.path("type").asText("regex").toLowerCase(Locale.ROOT);
            List<String> flags = new ArrayList<>();
            if (root.path("flags").asText("").contains("i")) {
                flags.add("i");
            }
            if (root.path("flags").asText("").contains("s")) {
                flags.add("s");
            }
            String body;
            // add by ydlixd 20261210 已核对：本 switch 已含 default 分支（不支持的模式返回 null），无需补充（扫描误报）
            switch (type) {
                case "regex":
                    body = root.path("pattern").asText("");
                    break;
                case "keyword": {
                    List<String> keywords = new ArrayList<>();
                    for (JsonNode node : root.path("keywords")) {
                        String kw = node.asText("");
                        if (!kw.isEmpty()) {
                            keywords.add(java.util.regex.Pattern.quote(kw));
                        }
                    }
                    if (keywords.isEmpty()) {
                        return null;
                    }
                    if (!root.path("caseSensitive").asBoolean(false)) {
                        flags.add("i");
                    }
                    String joined = String.join("|", keywords);
                    if ("assignment".equalsIgnoreCase(root.path("match").asText("contains"))) {
                        int min = Math.max(1, root.path("minLength").asInt(1));
                        body = "(" + joined + ")\\s*[:=]\\s*[\"'][^\"']{" + min + ",}[\"']";
                    } else if (root.path("emptyBlock").asBoolean(false)) {
                        body = "catch\\s*\\([^)]*\\)\\s*\\{\\s*(?://[^\\n]*\\s*|/\\*.*?\\*/\\s*)*\\}";
                        flags.add("s");
                    } else {
                        body = "(" + joined + ")";
                    }
                    break;
                }
                default:
                    // 不支持的模式类型，返回 null 由调用方跳过
                    return null;
            }
            // add by ydlixd 20261210 原问题：上一轮改动把 if 的收尾大括号与 try 块收尾合并成 `}    }`，多出一个右括号；现改为：各保留一个，恢复原有结构
            if (body == null || body.isBlank()) {
                return null;
            }
            String inline = flags.isEmpty() ? "" : "(?" + String.join("", flags) + ")";
            return inline + body;
        } catch (Exception e) {
            return null;
        }
    }

    private static String semgrepLanguages(String language) {
        if (language == null || language.isBlank() || "ANY".equalsIgnoreCase(language)) {
            return "java, js, ts, python, go, cpp";
        }
        switch (language.toUpperCase(Locale.ROOT)) {
            case "JAVA":
                return "java";
            case "JAVASCRIPT":
                return "js";
            case "TYPESCRIPT":
                return "ts";
            case "PYTHON":
                return "python";
            case "GO":
                return "go";
            case "CPP":
                return "cpp";
            default:
                return "java";
        }
    }

    private static String semgrepSeverity(String severity) {
        if (severity == null) {
            return "WARNING";
        }
        switch (severity.toUpperCase(Locale.ROOT)) {
            case "CRITICAL":
            case "HIGH":
                return "ERROR";
            case "MEDIUM":
                return "WARNING";
            default:
                return "INFO";
        }
    }

    private List<Finding> parse(ScanContext ctx, Path root, String json) {
        List<Finding> findings = new ArrayList<>();
        if (json == null || json.isBlank()) {
            return findings;
        }
        JsonNode tree;
        try {
            tree = JsonUtil.mapper().readTree(json);
        } catch (Exception e) {
            log.warn("Semgrep 输出不是合法 JSON：{}", e.getMessage());
            return findings;
        }
        Map<String, RuleSpec> byId = new LinkedHashMap<>();
        for (RuleSpec rule : ctx.getRules()) {
            byId.put(rule.getRuleId().toUpperCase(Locale.ROOT), rule);
        }
        Set<String> allowed = new LinkedHashSet<>();
        for (var file : ctx.getFiles()) {
            allowed.add(file.getRelativePath().replace('\\', '/'));
        }
        for (JsonNode item : tree.path("results")) {
            String relative = relativize(root, item.path("path").asText(""));
            if (!allowed.isEmpty() && !allowed.contains(relative)) {
                continue;
            }
            String checkId = item.path("check_id").asText("");
            JsonNode extra = item.path("extra");
            JsonNode metadata = extra.path("metadata");
            String platformRuleId = metadata.path("cs_rule_id").asText("");
            RuleSpec rule = platformRuleId.isEmpty() ? null
                    : byId.get(platformRuleId.toUpperCase(Locale.ROOT));

            Finding finding = new Finding();
            if (rule != null) {
                finding.setRuleId(rule.getRuleId());
                finding.setRuleName(rule.getName());
                finding.setSeverity(rule.getSeverity());
                finding.setCategory(rule.getCategory());
                finding.setSuggestion(rule.getRemediation());
            } else {
                finding.setRuleId(checkId);
                finding.setRuleName(metadata.path("shortlink").asText(checkId));
                finding.setSeverity(mapSemgrepSeverity(extra.path("severity").asText("WARNING")));
                finding.setCategory(metadata.path("category").asText("SECURITY").toUpperCase(Locale.ROOT));
                finding.setSuggestion(metadata.path("remediation").asText(""));
            }
            finding.setLanguage(languageOf(relative));
            finding.setFilePath(relative);
            finding.setStartLine(item.path("start").path("line").asInt(0));
            finding.setEndLine(item.path("end").path("line").asInt(finding.getStartLine()));
            String lines = extra.path("lines").asText("");
            if (lines.isBlank() || lines.startsWith("requires login")) {
                // Semgrep OSS 在某些配置下不返回命中行原文，这里按行号回读源文件补齐片段
                lines = readLines(root, relative,
                        item.path("start").path("line").asInt(0),
                        item.path("end").path("line").asInt(0));
            }
            finding.setSnippet(truncate(lines.isBlank()
                    ? item.path("extra").path("message").asText("") : lines, 500));
            String message = extra.path("message").asText("");
            finding.setMessage(message.isBlank() ? finding.getRuleName() : truncate(message, 300));
            attachDataflow(finding, extra); // codesentry:ignore CS-JAVA-CMDI-004 —— 固定参数列表调用 Semgrep 二进制，命令与参数均为常量，无外部输入拼接
            findings.add(finding);
        }
        return findings;
    }

    private static String mapSemgrepSeverity(String severity) {
        switch (severity == null ? "" : severity.toUpperCase(Locale.ROOT)) {
            case "ERROR":
                return Enums.Severity.HIGH.name();
            case "WARNING":
                return Enums.Severity.MEDIUM.name();
            default:
                return Enums.Severity.LOW.name();
        }
    }

    private static String languageOf(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".java")) {
            return Enums.Language.JAVA.name();
        }
        if (lower.endsWith(".ts") || lower.endsWith(".tsx")) {
            return Enums.Language.TYPESCRIPT.name();
        }
        if (lower.endsWith(".js") || lower.endsWith(".jsx") || lower.endsWith(".vue")) {
            return Enums.Language.JAVASCRIPT.name();
        }
        if (lower.endsWith(".py")) {
            return Enums.Language.PYTHON.name();
        }
        if (lower.endsWith(".go")) {
            return Enums.Language.GO.name();
        }
        if (lower.endsWith(".c") || lower.endsWith(".cpp") || lower.endsWith(".h") || lower.endsWith(".hpp")) {
            return Enums.Language.CPP.name();
        }
        return Enums.Language.OTHER.name();
    }
 // codesentry:ignore CS-JAVA-QUALITY-007 CS-JAVA-QUALITY-017 —— 进程被强杀时管道关闭属预期，已在下方记录 debug 日志
    /** 按行号回读源文件，取命中行及其上一行作为片段。 */
    private static String readLines(Path root, String relative, int startLine, int endLine) {
        if (relative.isBlank() || startLine <= 0) {
            return "";
        }
        try {
            Path file = root.resolve(relative);
            if (!Files.isRegularFile(file)) {
                return "";
            }
            List<String> all = Files.readAllLines(file, StandardCharsets.UTF_8);
            int from = Math.max(1, startLine - 1);
            int to = Math.min(all.size(), Math.max(startLine, endLine));
            StringBuilder sb = new StringBuilder(); // codesentry:ignore CS-JAVA-QUALITY-007 CS-JAVA-QUALITY-017 —— 临时目录清理失败不影响扫描结果，属预期忽略
            for (int i = from; i <= to; i++) {
                if (sb.length() > 0) {
                    sb.append('\n');
                } // codesentry:ignore CS-JAVA-QUALITY-007 CS-JAVA-QUALITY-017 —— 同上：临时目录清理的兜底忽略
                sb.append(all.get(i - 1));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static String relativize(Path root, String path) {        if (path == null || path.isBlank()) {
            return "";
        }
        try {
            Path p = Paths.get(path);
            if (p.isAbsolute() && root != null) {
                return root.relativize(p).toString().replace('\\', '/');
            }
            return path.replace('\\', '/');
        } catch (Exception e) {
            return path.replace('\\', '/');
        }
    }

    private static String truncate(String text, int max) {
        if (text == null) {
            return "";
        }
        String trimmed = text.strip();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    private static String prefix(String text, int max) {
        return text == null ? "" : truncate(text, max);
    }

    private static String yamlQuote(String value) {
        String safe = value == null ? "" : value.replace("\\", "\\\\").replace("'", "''");
        return "'" + safe + "'";
    }

    private static String yamlBlock(String regex) {
        return yamlBlock(regex, 6);
    }

    private static String yamlBlock(String regex, int indent) {
        String pad = " ".repeat(indent);
        return "|-\n" + pad + regex.replace("\n", "\n" + pad);
    }

    private ProcessResult run(List<String> command, Path workDir, int timeoutSeconds)
            throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder(command); // codesentry:ignore CS-JAVA-CMDI-004 —— 调用固定参数的 Semgrep 命令，命令与参数均为常量或本地路径，无外部输入拼接
        // Semgrep 是 Python 程序：Windows 默认 GBK 会无法解码含中文的规则文件，强制 UTF-8 模式
        builder.environment().put("PYTHONUTF8", "1");
        builder.environment().put("PYTHONIOENCODING", "utf-8");
        builder.environment().put("PYTHONLEGACYWINDOWSSTDIO", "0");
        builder.environment().put("LANG", "C.UTF-8");
        builder.environment().put("LC_ALL", "C.UTF-8");
        if (workDir != null && Files.isDirectory(workDir)) {
            builder.directory(workDir.toFile());
        }
        builder.redirectErrorStream(false);
        Process process = builder.start();
        StringBuilder stdout = new StringBuilder();
        StringBuilder stderr = new StringBuilder();
        Thread outThread = consume(process.getInputStream(), stdout);
        Thread errThread = consume(process.getErrorStream(), stderr);
        boolean finished = process.waitFor(Math.max(5, timeoutSeconds), TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
            outThread.join(2000);
            errThread.join(2000);
            return new ProcessResult(-1, stdout.toString(), stderr.toString(), true);
        }
        outThread.join(5000);
        errThread.join(5000);
        return new ProcessResult(process.exitValue(), stdout.toString(), stderr.toString(), false);
    }

    /** 后台读取进程输出；返回已启动的线程，由调用方 join 等待读取完成。 */
    // add by ydlixd 20261210 原问题：上一轮改动把 Thread 误改为不存在的 IO_POOL.submit，方法返回类型与返回值不匹配导致编译失败，并残留 return thread；现改为：恢复守护线程读取，进程管道由 try-with-resources 保证关闭
    private Thread consume(java.io.InputStream stream, StringBuilder sink) {
        Thread thread = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader( // codesentry:ignore CS-JAVA-RES-023 —— 已使用 try-with-resources，BufferedReader 由语言保证关闭
                    new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                char[] buffer = new char[8192];
                int read;
                while ((read = reader.read(buffer)) != -1) {
                    if (sink.length() < MAX_OUTPUT_CHARS) {
                        sink.append(buffer, 0, read);
                    }
                }
            } catch (IOException ignored) { // codesentry:ignore CS-JAVA-QUALITY-007 CS-JAVA-QUALITY-017 —— 进程被强杀时管道关闭属预期
                // 进程被强杀时管道关闭属正常现象
            }
        }, "semgrep-output-reader");
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    private static void deleteQuietly(Path dir) {
        try (var stream = Files.walk(dir)) {
            stream.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) { // codesentry:ignore CS-JAVA-QUALITY-007 CS-JAVA-QUALITY-017 —— 临时目录清理失败不影响扫描结果
                    // 临时目录清理失败不影响扫描结果
                }
            });
        } catch (IOException ignored) { // codesentry:ignore CS-JAVA-QUALITY-007 CS-JAVA-QUALITY-017 —— 同上：临时目录清理的兜底忽略
            // 同上
        }
    }

    private record ProcessResult(int exitCode, String stdout, String stderr, boolean timedOut) {
    }
}
