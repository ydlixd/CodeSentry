package com.codesentry.service.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 运行密钥解析：优先使用环境变量/配置；未配置时在数据目录生成并持久化随机密钥。
 *
 * <p>JWT 密钥和凭证加密/签名密钥分开保存。密钥文件不应提交到 Git；
 * 迁移或备份数据目录时应保留这些文件，否则历史仓库凭证和已签发令牌会失效。</p>
 */
@Slf4j
@Component
public class SecurityKeyService {

    private static final int MIN_KEY_BYTES = 32;
    private static final int GENERATED_BYTES = 48;

    private final String jwtSecret;
    private final String credentialKey;

    public SecurityKeyService(
            @Value("${codesentry.security.jwt-secret:}") String configuredJwtSecret,
            @Value("${codesentry.security.credential-key:}") String configuredCredentialKey,
            @Value("${codesentry.security.key-dir:./data/keys}") String keyDir) {
        Path dir = Paths.get(keyDir).toAbsolutePath().normalize();
        this.jwtSecret = resolve(configuredJwtSecret, dir.resolve("jwt-secret.key"), "JWT");
        this.credentialKey = resolve(configuredCredentialKey, dir.resolve("credential.key"), "credential");
    }

    public String jwtSecret() {
        return jwtSecret;
    }

    public String credentialKey() {
        return credentialKey;
    }

    private static String resolve(String configured, Path keyFile, String label) {
        String value = configured == null ? "" : configured.trim();
        if (!value.isEmpty()) {
            requireLength(value, label);
            return value;
        }
        try {
            if (Files.isRegularFile(keyFile)) {
                String existing = Files.readString(keyFile, StandardCharsets.UTF_8).trim();
                requireLength(existing, label);
                return existing;
            }
            Files.createDirectories(keyFile.getParent());
            byte[] random = new byte[GENERATED_BYTES];
            new SecureRandom().nextBytes(random);
            String generated = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
            try {
                Files.writeString(keyFile, generated + System.lineSeparator(), StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            } catch (FileAlreadyExistsException race) {
                String existing = Files.readString(keyFile, StandardCharsets.UTF_8).trim();
                requireLength(existing, label);
                return existing;
            }
            try {
                Files.setPosixFilePermissions(keyFile, PosixFilePermissions.fromString("rw-------"));
            } catch (UnsupportedOperationException | IOException ignored) {
                // Windows 等文件系统不支持 POSIX 权限，沿用系统默认 ACL。
            }
            log.warn("未配置 {}，已在 {} 生成本机随机密钥；请备份数据目录并妥善保管。", label, keyFile);
            return generated;
        } catch (IOException e) {
            throw new IllegalStateException("无法初始化 " + label + " 密钥: " + keyFile, e);
        }
    }

    private static void requireLength(String value, String label) {
        if (value == null || value.getBytes(StandardCharsets.UTF_8).length < MIN_KEY_BYTES) {
            throw new IllegalStateException(label + " 密钥至少需要 " + MIN_KEY_BYTES + " 字节");
        }
    }
}
