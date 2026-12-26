package com.codesentry.service.det;

import com.codesentry.engine.FileRef;
import com.codesentry.engine.builtin.Hashing;
import com.codesentry.engine.builtin.LanguageResolver;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 扫描文件收集器：遍历仓库工作目录，跳过版本库/依赖/构建目录，完成语言识别、文件哈希与行数统计。
 * <p>同时落实单文件 ≤ 1 MB、总量 ≤ 20000 个文件的硬性约束，超限文件记录跳过原因。</p>
 */
@Component
@Slf4j
public class ScanFileCollector {

    /** 单次遍历收集的最大文件数，防止超大仓库打爆内存。 */
    private static final int BINARY_PROBE_BYTES = 8192;

    /**
     * 遍历工作目录收集待分析文件。
     *
     * @param root          仓库根目录
     * @param maxFiles      文件总数上限
     * @param maxFileSizeKb 单文件大小上限（KB）
     * @param includeGlobs  包含路径通配，逗号分隔，可为空
     * @param excludeGlobs  排除路径通配，逗号分隔，可为空
     */
    public Collected collect(Path root,
                             int maxFiles,
                             int maxFileSizeKb,
                             String includeGlobs,
                             String excludeGlobs) {
        List<CollectedFile> analyzed = new ArrayList<>();
        List<CollectedFile> skipped = new ArrayList<>();
        List<PathMatcher> includes = buildMatchers(includeGlobs);
        List<PathMatcher> excludes = buildMatchers(excludeGlobs);
        long limitBytes = Math.max(1, maxFileSizeKb) * 1024L;
        int limit = Math.max(1, maxFiles);
        boolean[] truncated = {false};
        int[] visited = {0};

        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {

                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    if (dir.equals(root)) {
                        return FileVisitResult.CONTINUE;
                    }
                    if (LanguageResolver.isSkipDir(dir.getFileName().toString())) {
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (!attrs.isRegularFile()) {
                        return FileVisitResult.CONTINUE;
                    }
                    if (analyzed.size() + skipped.size() >= limit) {
                        truncated[0] = true;
                        return FileVisitResult.TERMINATE;
                    }
                    visited[0]++;
                    String relative = root.relativize(file).toString().replace('\\', '/');
                    String fileName = file.getFileName().toString();
                    String language = LanguageResolver.detect(fileName);
                    long size = attrs.size();

                    if (matchesAny(includes, relative)) {
                        // 显式包含规则命中，继续后续判断
                    } else if (!includes.isEmpty()) {
                        return FileVisitResult.CONTINUE;
                    }
                    if (matchesAny(excludes, relative)) {
                        skipped.add(new CollectedFile(new FileRef(relative, file.toString(), language, size),
                                null, 0, "EXCLUDED"));
                        return FileVisitResult.CONTINUE;
                    }
                    if (size <= 0) {
                        return FileVisitResult.CONTINUE;
                    }
                    if (size > limitBytes) {
                        skipped.add(new CollectedFile(new FileRef(relative, file.toString(), language, size),
                                null, 0, "OVERSIZE"));
                        return FileVisitResult.CONTINUE;
                    }
                    if (LanguageResolver.isBinaryExtension(fileName)) {
                        skipped.add(new CollectedFile(new FileRef(relative, file.toString(), language, size),
                                null, 0, "BINARY"));
                        return FileVisitResult.CONTINUE;
                    }
                    try {
                        byte[] bytes = Files.readAllBytes(file);
                        if (looksBinary(bytes)) {
                            skipped.add(new CollectedFile(new FileRef(relative, file.toString(), language, size),
                                    null, 0, "BINARY"));
                            return FileVisitResult.CONTINUE;
                        }
                        String content = new String(bytes, StandardCharsets.UTF_8);
                        String hash = Hashing.sha256Hex(content);
                        int lineTotal = countLines(content);
                        analyzed.add(new CollectedFile(new FileRef(relative, file.toString(), language, size),
                                hash, lineTotal, null));
                    } catch (IOException e) {
                        skipped.add(new CollectedFile(new FileRef(relative, file.toString(), language, size),
                                null, 0, "READ_ERROR"));
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException exc) {
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            log.warn("遍历工作目录 {} 失败：{}", root, e.getMessage());
        }

        analyzed.sort(Comparator.comparing(item -> item.getRef().getRelativePath()));
        skipped.sort(Comparator.comparing(item -> item.getRef().getRelativePath()));
        return new Collected(analyzed, skipped, truncated[0], visited[0]);
    }

    /** 构建 glob 路径匹配器列表。 */
    private List<PathMatcher> buildMatchers(String patterns) {
        if (patterns == null || patterns.isBlank()) {
            return List.of();
        }
        List<PathMatcher> matchers = new ArrayList<>();
        for (String part : patterns.split(",")) {
            String pattern = part.trim();
            if (pattern.isEmpty()) {
                continue;
            }
            try {
                matchers.add(FileSystems.getDefault().getPathMatcher("glob:" + pattern));
            } catch (IllegalArgumentException e) {
                log.warn("忽略非法路径通配：{}", pattern);
            }
        }
        return matchers;
    }

    /** 判断相对路径是否命中任一通配。 */
    private boolean matchesAny(List<PathMatcher> matchers, String relativePath) {
        if (matchers.isEmpty()) {
            return false;
        }
        Path path;
        try {
            path = Path.of(relativePath);
        } catch (RuntimeException e) {
            return false;
        }
        return matchers.stream().anyMatch(matcher -> matcher.matches(path));
    }

    /** 读取内容前 8 KB 探测 NUL 字节。 */
    private boolean looksBinary(byte[] bytes) {
        int limit = Math.min(bytes.length, BINARY_PROBE_BYTES);
        for (int i = 0; i < limit; i++) {
            if (bytes[i] == 0) {
                return true;
            }
        }
        return false;
    }

    /** 统计文本行数。 */
    private int countLines(String content) {
        if (content.isEmpty()) {
            return 0;
        }
        int lines = 1;
        for (int i = 0; i < content.length(); i++) {
            if (content.charAt(i) == '\n') {
                lines++;
            }
        }
        return lines;
    }

    /** 遍历结果：已分析文件与跳过文件。 */
    @Getter
    public static class Collected {

        /** 已分析文件。 */
        private final List<CollectedFile> analyzed;

        /** 跳过文件。 */
        private final List<CollectedFile> skipped;

        /** 是否因文件数上限被截断。 */
        private final boolean truncated;

        /** 实际访问的文件数。 */
        private final int visited;

        public Collected(List<CollectedFile> analyzed, List<CollectedFile> skipped,
                         boolean truncated, int visited) {
            this.analyzed = analyzed;
            this.skipped = skipped;
            this.truncated = truncated;
            this.visited = visited;
        }
    }

    /** 单个文件的收集结果。 */
    @Getter
    public static class CollectedFile {

        /** 文件引用。 */
        private final FileRef ref;

        /** 文件内容 SHA-256，跳过文件为 null。 */
        private final String fileHash;

        /** 总行数。 */
        private final int lineTotal;

        /** 跳过原因，正常分析为 null。 */
        private final String skipReason;

        public CollectedFile(FileRef ref, String fileHash, int lineTotal, String skipReason) {
            this.ref = ref;
            this.fileHash = fileHash;
            this.lineTotal = lineTotal;
            this.skipReason = skipReason;
        }
    }
}
