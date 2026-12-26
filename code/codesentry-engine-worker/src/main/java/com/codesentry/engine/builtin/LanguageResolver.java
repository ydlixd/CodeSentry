package com.codesentry.engine.builtin;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 语言与文件类型识别工具：按扩展名映射 Enums.Language，并给出目录/二进制文件跳过规则。
 * <p>内置正则引擎与扫描执行器共用同一套识别标准，避免两侧口径不一致。</p>
 */
public final class LanguageResolver {

    /** 遍历时整体跳过的目录名，覆盖依赖、构建产物与版本库元数据。 */
    private static final Set<String> SKIP_DIRS = Set.of(
            ".git", ".svn", ".hg", "node_modules", "target", "build", "dist", "out", "bin",
            ".idea", ".vscode", ".gradle", ".mvn", "vendor", "__pycache__", ".venv", "venv",
            "coverage", ".next", ".nuxt", ".cache", "logs", "data");

    /** 二进制或归档类扩展名，不进入文本分析。 */
    private static final Set<String> BINARY_EXTENSIONS = Set.of(
            "png", "jpg", "jpeg", "gif", "bmp", "ico", "webp", "tiff", "psd",
            "jar", "war", "ear", "zip", "gz", "tgz", "bz2", "xz", "rar", "7z", "tar",
            "class", "exe", "dll", "so", "dylib", "bin", "o", "a", "lib", "pdb",
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
            "woff", "woff2", "ttf", "otf", "eot",
            "mp3", "mp4", "avi", "mov", "mkv", "flv", "wav", "flac",
            "db", "sqlite", "mdb", "dat", "iso", "img", "keystore", "jks", "p12");

    /** 扩展名到语言的映射，未命中一律归 OTHER。 */
    private static final Map<String, String> EXTENSION_LANGUAGE = Map.ofEntries(
            Map.entry("java", "JAVA"),
            Map.entry("js", "JAVASCRIPT"),
            Map.entry("jsx", "JAVASCRIPT"),
            Map.entry("mjs", "JAVASCRIPT"),
            Map.entry("cjs", "JAVASCRIPT"),
            Map.entry("vue", "JAVASCRIPT"),
            Map.entry("ts", "TYPESCRIPT"),
            Map.entry("tsx", "TYPESCRIPT"),
            Map.entry("py", "PYTHON"),
            Map.entry("pyw", "PYTHON"),
            Map.entry("go", "GO"),
            Map.entry("c", "CPP"),
            Map.entry("cc", "CPP"),
            Map.entry("cpp", "CPP"),
            Map.entry("cxx", "CPP"),
            Map.entry("h", "CPP"),
            Map.entry("hh", "CPP"),
            Map.entry("hpp", "CPP"),
            Map.entry("hxx", "CPP"),
            Map.entry("sql", "SQL"),
            Map.entry("sh", "SHELL"),
            Map.entry("bash", "SHELL"),
            Map.entry("zsh", "SHELL"),
            Map.entry("ksh", "SHELL"),
            Map.entry("ps1", "SHELL"),
            Map.entry("bat", "SHELL"),
            Map.entry("cmd", "SHELL"));

    /** 无扩展名但按文本处理的关键文件名。 */
    private static final Set<String> TEXT_FILE_NAMES = Set.of(
            "dockerfile", "makefile", "jenkinsfile", "procfile", "gemfile", "rakefile", "pom");

    private LanguageResolver() {
    }

    /** 判断目录是否应整体跳过。 */
    public static boolean isSkipDir(String dirName) {
        if (dirName == null) {
            return true;
        }
        return SKIP_DIRS.contains(dirName.toLowerCase(Locale.ROOT));
    }

    /** 判断文件扩展名是否属于二进制类型。 */
    public static boolean isBinaryExtension(String fileName) {
        String ext = extension(fileName);
        return ext != null && BINARY_EXTENSIONS.contains(ext);
    }

    /** 按扩展名识别语言，返回值与 Enums.Language 一致。 */
    public static String detect(String fileName) {
        String ext = extension(fileName);
        if (ext == null) {
            String lower = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
            return TEXT_FILE_NAMES.contains(lower) ? "OTHER" : "OTHER";
        }
        String language = EXTENSION_LANGUAGE.get(ext);
        return language == null ? "OTHER" : language;
    }

    /** 取小写扩展名，无扩展名返回 null。 */
    public static String extension(String fileName) {
        if (fileName == null) {
            return null;
        }
        String name = fileName;
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return null;
        }
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** 语言是否为引擎可识别的枚举值，未知值归 OTHER。 */
    public static String normalize(String language) {
        if (language == null || language.isBlank()) {
            return "OTHER";
        }
        String upper = language.trim().toUpperCase(Locale.ROOT);
        List<String> known = List.of("JAVA", "JAVASCRIPT", "TYPESCRIPT", "PYTHON", "GO",
                "CPP", "SQL", "SHELL", "OTHER");
        return known.contains(upper) ? upper : "OTHER";
    }
}
