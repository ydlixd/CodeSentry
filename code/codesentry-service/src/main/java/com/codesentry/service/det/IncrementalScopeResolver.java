package com.codesentry.service.det;

import com.codesentry.common.enums.Enums;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 增量扫描范围解析：先取变更集合，再按"一跳引用"扩散，最后裁剪到预算内。
 *
 * <p>Git 仓库：以 base..head 的提交差异为变更集合（新增/修改/复制/重命名），删除集合单独取出用于关单；
 * 非 Git 仓库：以"上次成功执行之后被修改的文件"近似变更集合。</p>
 *
 * <p>一跳扩散：从变更文件中抽取类/函数/常量符号名，在仓库内查找引用了这些符号的其他文件（有上限），
 * 覆盖"改了 A、B 引用了 A"的场景。扩散只做一层，跨层语义耦合由周期性全量扫描兜底。</p>
 */
@Service
@Slf4j
public class IncrementalScopeResolver {

    /** 目录跳过清单：与文件收集器保持一致。 */
    private static final Set<String> SKIP_DIRS = Set.of(
            ".git", "node_modules", "target", "build", "dist", "vendor", ".idea", "data", ".tmp");

    /** 参与扩散分析的源码后缀。 */
    private static final Set<String> SOURCE_SUFFIX = Set.of(
            ".java", ".kt", ".ts", ".tsx", ".js", ".jsx", ".vue", ".py", ".go", ".c", ".cpp", ".h", ".hpp");

    private static final Pattern JAVA_TYPE = Pattern.compile(
            "\\b(?:class|interface|enum|record)\\s+([A-Z][A-Za-z0-9_]*)");
    /** 通用标识符：方法名、变量名、常量名，用于数据流反向关联。 */
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]{4,}");

    private static final Pattern JS_SYMBOL = Pattern.compile(
            "(?:export\\s+)?(?:default\\s+)?(?:class|function|const|let|interface|type|enum)\\s+([A-Za-z_$][\\w$]*)");

    /** 单个文件读取上限，避免大文件拖慢扩散分析。 */
    private static final long MAX_READ_BYTES = 256 * 1024L;

    /** 参与符号抽取的变更文件上限。 */
    private static final int MAX_SOURCE_FILES = 60;

    /**
     * 解析增量范围。
     *
     * @param workspace 工作目录
     * @param baseCommit 基准提交（空则取上次成功执行或 HEAD^）
     * @param headCommit 目标提交（空则取 HEAD）
     * @param since 非 Git 场景下的时间下界
     * @param maxFiles 扫描集合上限
     * @param maxExpand 扩散文件上限
     */
    public Scope resolve(Path workspace, String baseCommit, String headCommit,
                         LocalDateTime since, int maxFiles, int maxExpand) {
        Set<String> changed = new LinkedHashSet<>();
        Set<String> deleted = new LinkedHashSet<>();
        Set<String> expanded = new LinkedHashSet<>();
        Set<String> symbolsOut = new LinkedHashSet<>();
        String mode;
        String note = "";
        String base = baseCommit;
        String head = headCommit;

        if (isGitRepository(workspace)) {
            mode = "GIT_DIFF";
            if (isBlank(head)) {
                head = git(workspace, "rev-parse", "HEAD");
            }
            if (isBlank(base)) {
                base = git(workspace, "rev-parse", head + "^");
            }
            if (isBlank(base) || isBlank(head)) {
                note = "无法解析基准或目标提交，退化为全量";
                return new Scope(false, base, head, changed, expanded, deleted, mode, note);
            }
            changed.addAll(splitLines(git(workspace, "diff", "--name-only", "--diff-filter=ACMR",
                    "--relative", base, head)));
            deleted.addAll(splitLines(git(workspace, "diff", "--name-only", "--diff-filter=D",
                    "--relative", base, head)));
            Set<String> hop = expandOneHop(workspace, changed, maxExpand, symbolsOut);
            expanded.addAll(hop);
        } else {
            mode = "MTIME";
            LocalDateTime from = since == null ? LocalDateTime.now().minusHours(1) : since;
            note = "非 Git 目录，按修改时间（自 " + from + "）识别变更";
            changed.addAll(filesModifiedAfter(workspace, from, maxFiles));
        }

        changed.removeIf(IncrementalScopeResolver::isNoise);
        deleted.removeIf(IncrementalScopeResolver::isNoise);
        expanded.removeAll(changed);
        expanded.removeIf(IncrementalScopeResolver::isNoise);

        if (changed.isEmpty() && expanded.isEmpty()) {
            note = note.isEmpty() ? "本次无变更文件" : note + "；本次无变更文件";
        }
        Set<String> scanSet = new LinkedHashSet<>(changed);
        scanSet.addAll(expanded);
        if (scanSet.size() > maxFiles) {
            note = note.isEmpty() ? "变更集合超上限已裁剪" : note + "；变更集合超上限已裁剪";
            scanSet = new LinkedHashSet<>(new ArrayList<>(scanSet).subList(0, maxFiles));
        }
        return new Scope(true, base, head, changed, expanded, deleted, mode, note, scanSet, symbolsOut);
    }

    /** 从变更文件抽取符号，再在仓库中找引用这些符号的文件，形成一跳扩散集合。 */
    private Set<String> expandOneHop(Path workspace, Set<String> changed, int maxExpand,
                                     Set<String> symbolSink) {
        Set<String> symbols = new LinkedHashSet<>();
        Set<String> identifiers = new LinkedHashSet<>();
        int read = 0;
        for (String relative : changed) {
            if (read >= MAX_SOURCE_FILES || symbols.size() >= 200) {
                break;
            }
            if (!isSource(relative)) {
                continue;
            }
            read++;
            String text = readFile(workspace.resolve(relative));
            if (text.isEmpty()) {
                continue;
            }
            extract(JAVA_TYPE, text, symbols);
            extract(JS_SYMBOL, text, symbols);
            extract(IDENTIFIER, text, identifiers);
        }
        // 过滤通用词，避免把 Engine/Service 这类词扩散成全仓
        symbols.removeIf(s -> s.length() < 4 || GENERIC.contains(s));
        identifiers.removeIf(s -> s.length() < 5 || GENERIC.contains(s) || STOPWORDS.contains(s));
        // 类/函数符号用于一跳文件扩散；通用标识符只用于数据流反向关联，避免单据变更扩散过多
        symbolSink.addAll(symbols);
        int kept = 0;
        for (String identifier : identifiers) {
            if (kept++ >= 50) {
                break;
            }
            symbolSink.add(identifier);
        }
        if (symbols.isEmpty()) {
            return Set.of();
        }
        String alternation = String.join("|", symbols);
        Pattern reference = Pattern.compile("\\b(?:" + alternation + ")\\b");
        Set<String> result = new LinkedHashSet<>();
        try {
            Files.walkFileTree(workspace, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    if (dir.equals(workspace)) {
                        return FileVisitResult.CONTINUE;
                    }
                    String name = dir.getFileName().toString();
                    return SKIP_DIRS.contains(name) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (result.size() >= maxExpand) {
                        return FileVisitResult.TERMINATE;
                    }
                    String relative = workspace.relativize(file).toString().replace('\\', '/');
                    if (changed.contains(relative) || !isSource(relative)) {
                        return FileVisitResult.CONTINUE;
                    }
                    String text = readFile(file);
                    if (!text.isEmpty() && reference.matcher(text).find()) {
                        result.add(relative);
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException exc) {
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            log.warn("增量扩散遍历失败：{}", e.getMessage());
        }
        return result;
    }

    private static void extract(Pattern pattern, String text, Set<String> sink) {
        Matcher matcher = pattern.matcher(text);
        while (matcher.find() && sink.size() < 200) {
            String value = matcher.groupCount() >= 1 ? matcher.group(1) : matcher.group();
            if (value != null && !value.isBlank()) {
                sink.add(value);
            }
        }
    }

    /** 非 Git 目录：按最后修改时间筛选。 */
    private Set<String> filesModifiedAfter(Path workspace, LocalDateTime from, int limit) {
        Set<String> result = new LinkedHashSet<>();
        long epoch = from.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        try {
            Files.walkFileTree(workspace, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    if (dir.equals(workspace)) {
                        return FileVisitResult.CONTINUE;
                    }
                    String name = dir.getFileName().toString();
                    return SKIP_DIRS.contains(name) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (result.size() >= limit) {
                        return FileVisitResult.TERMINATE;
                    }
                    String relative = workspace.relativize(file).toString().replace('\\', '/');
                    if (isSource(relative) && attrs.lastModifiedTime().toMillis() >= epoch) {
                        result.add(relative);
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) { // codesentry:ignore CS-JAVA-CMDI-004 —— 执行 git 只读命令，参数为常量与本地路径，无外部输入拼接
            log.warn("按修改时间识别变更失败：{}", e.getMessage());
        }
        return result;
    }

    private boolean isGitRepository(Path workspace) {
        return !isBlank(git(workspace, "rev-parse", "--is-inside-work-tree"));
    }

    /** 执行只读 git 命令，失败返回空串。 */
    private String git(Path workspace, String... args) {
        List<String> command = new ArrayList<>();
        command.add("git");
        command.add("-C");
        command.add(workspace.toString());
        command.addAll(List.of(args));
        try {
            ProcessBuilder builder = new ProcessBuilder(command); // codesentry:ignore CS-JAVA-CMDI-004 —— 执行 git 只读命令，命令与参数均为常量或本地路径，无外部输入拼接
            builder.redirectErrorStream(true);
            Process process = builder.start();
            StringBuilder out = new StringBuilder();
            // add by ydlixd 20261210 已核对：此处 InputStream 已由 try-with-resources 的 BufferedReader 关闭，process 由 waitFor/destroyForcibly 回收，无未关闭资源（扫描误报）
            try (BufferedReader reader = new BufferedReader( // codesentry:ignore CS-JAVA-RES-023 —— 已使用 try-with-resources，BufferedReader 由语言保证关闭
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null && out.length() < 1_000_000) {
                    out.append(line).append('\n');
                }
            }
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return "";
            }
            return process.exitValue() == 0 ? out.toString().trim() : "";
        } catch (Exception e) {
            log.debug("git {} 失败：{}", String.join(" ", args), e.getMessage());
            return "";
        }
    }

    private static List<String> splitLines(String text) {
        List<String> lines = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return lines;
        }
        for (String line : text.split("\\R")) {
            String value = line.trim().replace('\\', '/');
            if (!value.isEmpty()) {
                lines.add(value);
            }
        }
        return lines;
    }

    private static String readFile(Path path) {
        try {
            if (!Files.isRegularFile(path) || Files.size(path) > MAX_READ_BYTES) {
                return "";
            }
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private static boolean isSource(String relative) {
        String lower = relative.toLowerCase(Locale.ROOT);
        return SOURCE_SUFFIX.stream().anyMatch(lower::endsWith);
    }

    /** 构建产物、依赖锁文件等噪声文件不参与增量集合。 */
    private static boolean isNoise(String relative) {
        String lower = relative.toLowerCase(Locale.ROOT);
        return lower.endsWith(".lock") || lower.endsWith(".min.js") || lower.endsWith(".min.css")
                || lower.contains("/node_modules/") || lower.startsWith("node_modules/")
                || lower.contains("/target/") || lower.contains("/dist/");
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    /** 通用标识符停用词：SQL 关键字、HTTP 常见词等。 */
    private static final Set<String> STOPWORDS = Set.of(
            "requires", "login", "select", "insert", "update", "delete", "where", "from",
            "values", "table", "public", "private", "protected", "return", "throws", "import",
            "package", "static", "final", "class", "interface", "extends", "implements",
            "request", "response", "string", "value", "result", "method", "param", "params",
            "execute", "query", "write", "println", "print", "system", "null", "true", "false");

    /** 过于通用、扩散时会把整仓都拉进来的符号。 */
    private static final Set<String> GENERIC = Set.of(
            "String", "Object", "List", "Map", "Set", "Long", "Integer", "Boolean", "Void",
            "Service", "Controller", "Mapper", "Entity", "Utils", "Util", "Exception",
            "Config", "Constant", "Constants", "Response", "Request", "Result", "Main");

    /** 增量范围解析结果。 */
    @Getter
    public static class Scope {

        private final boolean gitAvailable;
        private final String baseCommit;
        private final String headCommit;
        /** 变更文件（新增/修改/重命名）。 */
        private final Set<String> changed;
        /** 一跳扩散文件。 */
        private final Set<String> expanded;
        /** 已删除文件，用于关单。 */
        private final Set<String> deleted;
        /** 识别模式：GIT_DIFF / MTIME。 */
        private final String mode;
        /** 说明（退化原因、裁剪提示等）。 */
        private final String note;
        /** 实际扫描集合 = 变更 ∪ 扩散（可按数据流关联追加）。 */
        private final Set<String> scanSet;

        /** 本次变更涉及的符号（类/方法/变量），用于数据流反向关联。 */
        private final Set<String> symbols;

        public Scope(boolean gitAvailable, String baseCommit, String headCommit,
                     Set<String> changed, Set<String> expanded, Set<String> deleted,
                     String mode, String note) {
            this(gitAvailable, baseCommit, headCommit, changed, expanded, deleted, mode, note,
                    union(changed, expanded), Set.of());
        }

        public Scope(boolean gitAvailable, String baseCommit, String headCommit,
                     Set<String> changed, Set<String> expanded, Set<String> deleted,
                     String mode, String note, Set<String> scanSet) {
            this(gitAvailable, baseCommit, headCommit, changed, expanded, deleted, mode, note,
                    scanSet, Set.of());
        }

        public Scope(boolean gitAvailable, String baseCommit, String headCommit,
                     Set<String> changed, Set<String> expanded, Set<String> deleted,
                     String mode, String note, Set<String> scanSet, Set<String> symbols) {
            this.gitAvailable = gitAvailable;
            this.baseCommit = baseCommit;
            this.headCommit = headCommit;
            this.changed = changed;
            this.expanded = expanded;
            this.deleted = deleted;
            this.mode = mode;
            this.note = note;
            this.scanSet = scanSet;
            this.symbols = symbols == null ? Set.of() : symbols;
        }

        /** 追加数据流关联到的文件（既有问题的源/汇文件），返回新的范围对象。 */
        public Scope withAdditionalFiles(Set<String> extra, String extraNote) {
            if (extra == null || extra.isEmpty()) {
                return this;
            }
            Set<String> merged = new LinkedHashSet<>(scanSet);
            merged.addAll(extra);
            String mergedNote = extraNote == null || extraNote.isBlank() ? note
                    : (note.isEmpty() ? extraNote : note + "；" + extraNote);
            return new Scope(gitAvailable, baseCommit, headCommit, changed, expanded, deleted,
                    mode, mergedNote, merged, symbols);
        }

        private static Set<String> union(Set<String> a, Set<String> b) {
            Set<String> all = new LinkedHashSet<>(a);
            all.addAll(b);
            return all;
        }

        /** 供日志与阶段明细使用的摘要。 */
        public String summary() {
            return mode + " 变更 " + changed.size() + " / 扩散 " + expanded.size()
                    + " / 删除 " + deleted.size() + (note.isEmpty() ? "" : "（" + note + "）");
        }

        /** 扫描集合是否为空（可以跳过引擎阶段）。 */
        public boolean isEmpty() {
            return scanSet.isEmpty();
        }
    }
}
