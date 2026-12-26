package com.codesentry.engine;

/**
 * 文件引用：扫描执行器遍历仓库后交给引擎的最小文件描述，只暴露路径、语言与大小。
 */
public class FileRef {

    /** 仓库内相对路径（统一使用 / 分隔）。 */
    private final String relativePath;

    /** 磁盘绝对路径。 */
    private final String absolutePath;

    /** 识别出的语言，取值与 Enums.Language 一致。 */
    private final String language;

    /** 文件字节数。 */
    private final long sizeBytes;

    public FileRef(String relativePath, String absolutePath, String language, long sizeBytes) {
        this.relativePath = relativePath;
        this.absolutePath = absolutePath;
        this.language = language;
        this.sizeBytes = sizeBytes;
    }

    public String getRelativePath() {
        return relativePath;
    }

    public String getAbsolutePath() {
        return absolutePath;
    }

    public String getLanguage() {
        return language;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    /** 文件名（含扩展名）。 */
    public String fileName() {
        if (relativePath == null) {
            return "";
        }
        int idx = relativePath.lastIndexOf('/');
        return idx < 0 ? relativePath : relativePath.substring(idx + 1);
    }
}
