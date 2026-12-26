package com.codesentry.engine.builtin;

import com.codesentry.common.util.JsonUtil;
import com.codesentry.engine.RuleSpec;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 规则模式解析器与匹配器：把 rule_definition.pattern_json 解析为可执行匹配逻辑。
 * <p>支持四类模式：regex（正则）、keyword（关键字/赋值/空块）、metric（关键字度量与超长方法），
 * 其余模式（如 vulnMatch）由外部引擎实现，内置引擎跳过。</p>
 */
public final class RulePattern {

    /** 单规则单文件最大命中数，防止正则灾难性回溯导致结果爆炸。 */
    private static final int MAX_HITS = 500;

    /** 模式类型。 */
    private enum Type {
        REGEX, KEYWORD, METRIC
    }

    /** 方法签名近似识别表达式，用于超长方法度量。 */
    private static final Pattern METHOD_SIGNATURE = Pattern.compile(
            "^\\s*(?:(?:public|private|protected|static|final|abstract|synchronized|native|default|strictfp|transient)\\s+)*"
                    + "[\\w$<>\\[\\],\\s\\.]+\\s+[\\w$]+\\s*\\([^;{}]*\\)\\s*(?:throws\\s+[\\w\\s,\\.]+)?\\s*\\{?\\s*$");

    /** Java 控制结构关键字，避免误判为方法声明。 */
    private static final List<String> NON_METHOD_PREFIX = List.of(
            "if ", "for ", "while ", "switch ", "catch ", "return ", "new ", "else ", "do ",
            "synchronized (", "try ");

    private final Type type;
    private final Pattern regex;
    private final List<String> keywords;
    private final String matchMode;
    private final int minLength;
    private final String contextKeyword;
    private final boolean caseSensitive;
    private final Integer maxMethodLines;
    private final String message;

    private RulePattern(Type type,
                        Pattern regex,
                        List<String> keywords,
                        String matchMode,
                        int minLength,
                        String contextKeyword,
                        boolean caseSensitive,
                        Integer maxMethodLines,
                        String message) {
        this.type = type;
        this.regex = regex;
        this.keywords = keywords == null ? List.of() : keywords;
        this.matchMode = matchMode;
        this.minLength = minLength;
        this.contextKeyword = contextKeyword;
        this.caseSensitive = caseSensitive;
        this.maxMethodLines = maxMethodLines;
        this.message = message;
    }

    /**
     * 解析规则模式；模式不受内置引擎支持或正则非法时返回 null，由调用方跳过该规则。
     */
    public static RulePattern parse(RuleSpec rule) {
        if (rule == null || rule.getPatternJson() == null || rule.getPatternJson().isBlank()) {
            return null;
        }
        String raw = rule.getPatternJson().trim();
        JsonNode root = null;
        try {
            root = JsonUtil.mapper().readTree(raw);
        } catch (Exception e) {
            root = null;
        }
        if (root == null || root.isNull() || !root.isObject()) {
            // 兼容 pattern_json 直接存纯正则文本的历史数据
            Pattern plain = compile(raw, "");
            return plain == null ? null : new RulePattern(Type.REGEX, plain, List.of(), "regex", 0, null, true, null, null);
        }
        String typeText = root.path("type").asText("regex").toLowerCase(Locale.ROOT);
        String message = textOrNull(root, "message");
        // add by ydlixd 20261210 已核对：本 switch 已含 default 分支（不支持的模式返回 null），无需补充（扫描误报）
        switch (typeText) {
            case "regex": {
                Pattern pattern = compile(root.path("pattern").asText(""), root.path("flags").asText(""));
                if (pattern == null) {
                    return null;
                }
                return new RulePattern(Type.REGEX, pattern, List.of(), "regex", 0, null, true, null, message);
            }
            case "keyword": {
                List<String> keywords = readKeywords(root);
                if (keywords.isEmpty()) {
                    return null;
                }
                boolean caseSensitive = root.path("caseSensitive").asBoolean(false);
                String context = textOrNull(root, "context");
                if (root.path("emptyBlock").asBoolean(false)) {
                    // 空 catch 块：允许大括号内仅有空白或注释
                    Pattern emptyBlock = compile("catch\\s*\\([^)]*\\)\\s*\\{\\s*(?://[^\\n]*\\s*|/\\*.*?\\*/\\s*)*\\}",
                            "s");
                    if (emptyBlock == null) {
                        return null;
                    }
                    return new RulePattern(Type.KEYWORD, emptyBlock, keywords, "emptyBlock", 0, context,
                            caseSensitive, null, message);
                }
                String mode = root.path("match").asText("contains");
                if ("assignment".equalsIgnoreCase(mode)) {
                    int min = Math.max(1, root.path("minLength").asInt(1));
                    return new RulePattern(Type.KEYWORD, null, keywords, "assignment", min, context,
                            caseSensitive, null, message);
                }
                return new RulePattern(Type.KEYWORD, null, keywords, "contains", 0, context,
                        caseSensitive, null, message);
            }
            case "metric": {
                List<String> keywords = readKeywords(root);
                if (!keywords.isEmpty()) {
                    boolean caseSensitive = root.path("caseSensitive").asBoolean(false);
                    return new RulePattern(Type.METRIC, null, keywords, "contains", 0, null,
                            caseSensitive, null, message);
                }
                int maxLines = resolveMaxLines(root, rule);
                return new RulePattern(Type.METRIC, null, List.of(), "longMethod", 0, null,
                        true, maxLines, message);
            }
            default:
                // vulnMatch / 外部查询语句等模式由专用引擎执行
                return null;
        }
    }

    /** 规则说明，供执行器填充 Finding.message。 */
    public String getMessage() {
        return message;
    }

    /**
     * 在文件内容中扫描命中位置。
     *
     * @param content 文件全文
     * @return 命中列表，按行号升序；无命中返回空列表
     */
    public List<Hit> scan(String content) {
        if (content == null || content.isEmpty()) {
            return List.of();
        }
        List<Hit> hits = new ArrayList<>();
        switch (type) {
            case REGEX:
                scanRegex(content, hits);
                break;
            case KEYWORD:
                if ("emptyBlock".equals(matchMode)) {
                    scanRegex(content, hits);
                } else {
                    scanKeyword(content, hits);
                }
                break;
            case METRIC:
                if ("longMethod".equals(matchMode)) {
                    scanLongMethod(content, hits);
                } else {
                    scanKeyword(content, hits);
                }
                break;
            default:
                break;
        }
        return hits;
    }

    /** 全量正则扫描，命中位置换算为行号并截取代码片段。 */
    private void scanRegex(String content, List<Hit> hits) {
        if (regex == null || content.isEmpty()) {
            return;
        }
        int[] starts = lineStarts(content);
        Matcher matcher = regex.matcher(content);
        int zeroWidthGuard = 0;
        while (matcher.find() && hits.size() < MAX_HITS) {
            int startOffset = matcher.start();
            int endOffset = Math.max(startOffset, matcher.end() - 1);
            int startLine = lineOf(starts, startOffset);
            int endLine = lineOf(starts, endOffset);
            hits.add(new Hit(startLine, endLine, sliceLines(content, starts, startLine, endLine)));
            if (matcher.end() == matcher.start() && ++zeroWidthGuard > 1000) {
                break;
            }
        }
    }

    /** 逐行关键字扫描：支持包含、赋值与上下文限定三种判定。 */
    private void scanKeyword(String content, List<Hit> hits) {
        String[] lines = content.split("\n", -1);
        for (int i = 0; i < lines.length && hits.size() < MAX_HITS; i++) {
            String line = stripCarriageReturn(lines[i]);
            if (line.isBlank() || !matchedKeyword(line, lines, i)) {
                continue;
            }
            hits.add(new Hit(i + 1, i + 1, clip(line.strip())));
        }
    }

    /** 判断某一行是否命中规则关键字（含赋值与上下文判断）。 */
    private boolean matchedKeyword(String line, String[] lines, int index) {
        for (String keyword : keywords) {
            if (!lineContains(line, keyword)) {
                continue;
            }
            if ("assignment".equals(matchMode) && !assignmentMatched(line, keyword)) {
                continue;
            }
            if (contextKeyword != null && !contextMatched(lines, index)) {
                continue;
            }
            return true;
        }
        return false;
    }

    /** 赋值模式：关键字后紧跟等号或冒号，且字面量长度达到阈值。 */
    private boolean assignmentMatched(String line, String keyword) {
        String quoted = "(?:" + "\"([^\"]{" + minLength + ",})\""
                + "|'([^']{" + minLength + ",})'"
                + "|([^\\s;,})\\]]{" + minLength + ",})" + ")";
        String expression = "(?i)(?:^|\\W)" + Pattern.quote(keyword) + "\\s*[:=]\\s*" + quoted;
        try {
            return Pattern.compile(expression).matcher(line).find();
        } catch (PatternSyntaxException e) {
            return false;
        }
    }

    /** 上下文关键字判定：命中行前后两行内出现上下文关键字即视为有效命中。 */
    private boolean contextMatched(String[] lines, int index) {
        int from = Math.max(0, index - 2);
        int to = Math.min(lines.length - 1, index + 2);
        for (int i = from; i <= to; i++) {
            if (lineContains(stripCarriageReturn(lines[i]), contextKeyword)) {
                return true;
            }
        }
        return false;
    }

    /** 超长方法扫描：识别方法声明并做花括号配对，统计方法体行数。 */
    private void scanLongMethod(String content, List<Hit> hits) {
        if (maxMethodLines == null || maxMethodLines <= 0) {
            return;
        }
        String[] lines = content.split("\n", -1);
        int index = 0;
        while (index < lines.length && hits.size() < MAX_HITS) {
            String line = stripCarriageReturn(lines[index]);
            String trimmed = line.strip();
            boolean controlStructure = NON_METHOD_PREFIX.stream().anyMatch(trimmed::startsWith);
            if (trimmed.isEmpty() || trimmed.startsWith("//") || trimmed.startsWith("*")
                    || trimmed.startsWith("/*") || !trimmed.contains("(") || controlStructure
                    || !METHOD_SIGNATURE.matcher(line).matches()) {
                index++;
                continue;
            }
            int endIndex = findMethodEnd(lines, index);
            if (endIndex < 0) {
                index++;
                continue;
            }
            int methodLines = endIndex - index + 1;
            if (methodLines > maxMethodLines) {
                String snippet = clip(trimmed) + " ... 方法体共 " + methodLines + " 行";
                hits.add(new Hit(index + 1, endIndex + 1, snippet));
            }
            index = endIndex + 1;
        }
    }

    /** 从方法声明行开始做花括号配对，返回方法结束行下标；未闭合返回 -1。 */
    private int findMethodEnd(String[] lines, int startIndex) {
        int depth = 0;
        boolean opened = false;
        for (int i = startIndex; i < lines.length; i++) {
            String normalized = stripStringLiterals(stripCarriageReturn(lines[i]));
            for (int c = 0; c < normalized.length(); c++) {
                char ch = normalized.charAt(c);
                if (ch == '{') {
                    depth++;
                    opened = true;
                } else if (ch == '}') {
                    depth--;
                    if (opened && depth == 0) {
                        return i;
                    }
                }
            }
            // 声明行之后两行仍未出现左花括号，视为接口方法或声明，不做度量
            if (!opened && i > startIndex + 1) {
                return -1;
            }
        }
        return -1;
    }

    /** 去除字符串字面量，避免字符串内的花括号干扰配对。 */
    private static String stripStringLiterals(String line) {
        return line.replaceAll("\"(?:\\\\.|[^\"\\\\])*\"", "\"\"")
                .replaceAll("'(?:\\\\.|[^'\\\\])*'", "''");
    }

    /** 计算每行起始下标。 */
    private static int[] lineStarts(String content) {
        List<Integer> starts = new ArrayList<>();
        starts.add(0);
        for (int i = 0; i < content.length(); i++) {
            if (content.charAt(i) == '\n') {
                starts.add(i + 1);
            }
        }
        int[] array = new int[starts.size()];
        for (int i = 0; i < array.length; i++) {
            array[i] = starts.get(i);
        }
        return array;
    }

    /** 根据偏移量计算行号，从 1 开始。 */
    private static int lineOf(int[] lineStarts, int offset) {
        int index = Arrays.binarySearch(lineStarts, offset);
        if (index >= 0) {
            return index + 1;
        }
        int insertion = -index - 2;
        return Math.max(1, insertion + 1);
    }

    /** 截取指定行区间的代码片段，最多 2000 字。 */
    private static String sliceLines(String content, int[] starts, int startLine, int endLine) {
        int from = Math.max(0, starts[Math.min(starts.length, Math.max(1, startLine)) - 1]);
        int to;
        if (endLine + 1 <= starts.length - 1) {
            to = starts[endLine + 1];
        } else {
            to = content.length();
        }
        String snippet = content.substring(from, Math.min(to, content.length())).strip();
        return clip(snippet);
    }

    /** 片段裁剪到 2000 字符并去除首尾空白。 */
    private static String clip(String text) {
        if (text == null) {
            return "";
        }
        String normalized = text.strip();
        return normalized.length() > 2000 ? normalized.substring(0, 2000) : normalized;
    }

    /** 大小写敏感的行包含判断。 */
    private boolean lineContains(String line, String keyword) {
        if (keyword == null || keyword.isEmpty()) {
            return false;
        }
        return caseSensitive ? line.contains(keyword) : line.toLowerCase(Locale.ROOT).contains(keyword.toLowerCase(Locale.ROOT));
    }

    /** 去除行尾回车符。 */
    private static String stripCarriageReturn(String line) {
        return line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
    }

    /** 读取关键字数组。 */
    private static List<String> readKeywords(JsonNode root) {
        List<String> keywords = new ArrayList<>();
        JsonNode node = root.path("keywords");
        if (node.isArray()) {
            for (JsonNode item : node) {
                String value = item.asText("");
                if (!value.isEmpty()) {
                    keywords.add(value);
                }
            }
        }
        return keywords;
    }

    /** 解析超长方法阈值：优先 pattern_json.maxLines，其次规则参数 maxLines，最后默认 80。 */
    private static int resolveMaxLines(JsonNode root, RuleSpec rule) {
        if (root.hasNonNull("maxLines")) {
            return root.path("maxLines").asInt(80);
        }
        String param = rule.getParams().get("maxLines");
        if (param != null) {
            try {
                return Integer.parseInt(param.trim());
            } catch (NumberFormatException ignored) {
                return 80;
            }
        }
        return 80;
    }

    /** 读取可选文本字段。 */
    private static String textOrNull(JsonNode root, String field) {
        JsonNode node = root.get(field);
        return node == null || node.isNull() ? null : node.asText();
    }

    /** 编译正则，flags 支持 i/m/s/x/u 字母组合；非法表达式返回 null。 */
    private static Pattern compile(String pattern, String flags) {
        if (pattern == null || pattern.isBlank()) {
            return null;
        }
        int options = 0;
        if (flags != null) {
            for (char c : flags.toCharArray()) {
                switch (c) {
                    case 'i' -> options |= Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
                    case 'm' -> options |= Pattern.MULTILINE;
                    case 's' -> options |= Pattern.DOTALL;
                    case 'x' -> options |= Pattern.COMMENTS;
                    case 'u' -> options |= Pattern.UNICODE_CASE;
                    default -> {
                        // 未知标记忽略，保持与外部引擎 flags 兼容
                    }
                }
            }
        }
        try {
            return Pattern.compile(pattern, options);
        } catch (PatternSyntaxException e) {
            return null;
        }
    }

    /** 单条命中：行号区间与代码片段。 */
    public static final class Hit {

        private final int startLine;
        private final int endLine;
        private final String snippet;

        public Hit(int startLine, int endLine, String snippet) {
            this.startLine = startLine;
            this.endLine = endLine;
            this.snippet = snippet;
        }

        public int getStartLine() {
            return startLine;
        }

        public int getEndLine() {
            return endLine;
        }

        public String getSnippet() {
            return snippet;
        }
    }
}
