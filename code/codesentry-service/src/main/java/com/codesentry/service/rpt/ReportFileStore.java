package com.codesentry.service.rpt;

import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * 报表文件仓库：统一管理 codesentry.report.output-dir 下的落盘、路径解析与 SHA-256 校验值计算。
 * 所有相对路径均以输出根目录为基准，避免目录穿越。
 */
@Component
public class ReportFileStore {

    private final Path root;

    public ReportFileStore(@Value("${codesentry.report.output-dir:./data/reports}") String outputDir) {
        this.root = Paths.get(outputDir).toAbsolutePath().normalize();
    }

    /** 写入文件并返回相对路径（统一使用 / 分隔），失败抛 CS-RPT-7012。 */
    public String store(String folder, String fileName, byte[] content) {
        try {
            Path directory = root.resolve(folder).normalize();
            Files.createDirectories(directory);
            Path target = directory.resolve(fileName).normalize();
            if (!target.startsWith(root)) {
                throw new BizException(ErrorCodes.RPT_GENERATE_FAILED, "报表文件路径非法：" + fileName);
            }
            Files.write(target, content);
            return root.relativize(target).toString().replace('\\', '/');
        } catch (IOException e) {
            throw new BizException(ErrorCodes.RPT_GENERATE_FAILED, "报表文件写入失败：" + e.getMessage(), e);
        }
    }

    /** 相对路径解析为绝对路径。 */
    public Path absolute(String relativePath) {
        return root.resolve(relativePath).normalize();
    }

    /** 判断相对路径对应的文件是否真实存在。 */
    public boolean exists(String relativePath) {
        return relativePath != null && !relativePath.isBlank() && Files.isRegularFile(absolute(relativePath));
    }

    /** 计算字节内容的 SHA-256 十六进制小写摘要。 */
    public static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (Exception e) {
            throw new BizException(ErrorCodes.RPT_GENERATE_FAILED, "SHA-256 计算失败", e);
        }
    }

    /** 计算文件内容的 SHA-256 十六进制小写摘要。 */
    public static String sha256(Path path) {
        try {
            return sha256(Files.readAllBytes(path));
        } catch (IOException e) {
            throw new BizException(ErrorCodes.RPT_GENERATE_FAILED, "读取文件失败：" + path, e);
        }
    }
}
