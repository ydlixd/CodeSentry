package com.codesentry.engine.builtin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 文本文件读取器：带大小上限与二进制探测，保证引擎只处理可解析的文本内容。
 */
public final class TextFileReader {

    /** 二进制探测窗口字节数。 */
    private static final int BINARY_PROBE_BYTES = 8192;

    private TextFileReader() {
    }

    /**
     * 读取文件文本；文件不存在、超限或判定为二进制时返回 null。
     *
     * @param absolutePath   文件绝对路径
     * @param maxFileSizeKb  单文件大小上限（KB）
     */
    public static String read(String absolutePath, int maxFileSizeKb) {
        if (absolutePath == null || absolutePath.isBlank()) {
            return null;
        }
        Path path;
        try {
            path = Paths.get(absolutePath);
        } catch (RuntimeException e) {
            return null;
        }
        try {
            if (!Files.isRegularFile(path)) {
                return null;
            }
            long size = Files.size(path);
            long limit = Math.max(1, maxFileSizeKb) * 1024L;
            if (size <= 0 || size > limit) {
                return null;
            }
            byte[] bytes = Files.readAllBytes(path);
            if (looksBinary(bytes)) {
                return null;
            }
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }

    /** 通过 NUL 字节探测二进制内容。 */
    private static boolean looksBinary(byte[] bytes) {
        int limit = Math.min(bytes.length, BINARY_PROBE_BYTES);
        for (int i = 0; i < limit; i++) {
            if (bytes[i] == 0) {
                return true;
            }
        }
        return false;
    }
}
