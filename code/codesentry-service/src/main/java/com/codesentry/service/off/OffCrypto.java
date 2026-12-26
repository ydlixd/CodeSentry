package com.codesentry.service.off;

import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;

/**
 * 离线能力加解密工具：Base64 解码、SHA-256 摘要与 HMAC-SHA256 签名校验。
 * <p>签名算法与证据包保持一致：密钥取配置 {@code codesentry.security.credential-key} 的 UTF-8 字节，
 * MAC 输出再做标准 Base64（带填充）编码；校验使用常量时间比较，避免时序侧信道。</p>
 */
public final class OffCrypto {

    /** 签名算法名。 */
    public static final String HMAC_ALGORITHM = "HmacSHA256";

    private OffCrypto() {
    }

    /**
     * 解码 Base64 文本（忽略空白字符，兼容标准与 URL 安全字符集）。
     *
     * @param value Base64 文本
     * @return 解码后的字节
     * @throws BizException Base64 非法或内容为空时抛 CS-SYS-1001
     */
    public static byte[] decodeBase64(String value) {
        if (value == null || value.isBlank()) {
            throw BizException.invalid("Base64 内容不能为空");
        }
        String normalized = value.replaceAll("\\s+", "");
        try {
            byte[] bytes = Base64.getDecoder().decode(normalized);
            if (bytes.length == 0) {
                throw BizException.invalid("Base64 内容不能为空");
            }
            return bytes;
        } catch (IllegalArgumentException e) {
            try {
                byte[] bytes = Base64.getUrlDecoder().decode(normalized);
                if (bytes.length == 0) {
                    throw BizException.invalid("Base64 内容不能为空");
                }
                return bytes;
            } catch (IllegalArgumentException ignored) {
                throw BizException.invalid("内容不是合法的 Base64 编码");
            }
        }
    }

    /**
     * 计算 HMAC-SHA256 并以标准 Base64 输出（测试脚本按同一算法生成签名）。
     *
     * @param key  密钥原文，UTF-8 编码后作为 MAC 密钥
     * @param data 参与签名的原始字节
     * @return Base64 编码的签名值
     */
    public static String hmacSha256Base64(String key, byte[] data) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            return Base64.getEncoder().encodeToString(mac.doFinal(data));
        } catch (Exception e) {
            throw new BizException(ErrorCodes.SYS_INTERNAL, "签名计算失败：" + e.getMessage(), e);
        }
    }

    /**
     * 校验签名是否与 {@code data} 的 HMAC-SHA256 一致。
     * <p>签名非法（不是 Base64、长度不符或值不符）统一返回 false，由调用方决定错误码。</p>
     *
     * @param key       密钥原文
     * @param data      参与签名的原始字节
     * @param signature 待校验的 Base64 签名
     * @return 是否一致
     */
    public static boolean hmacMatches(String key, byte[] data, String signature) {
        if (key == null || data == null || signature == null || signature.isBlank()) {
            return false;
        }
        byte[] provided = decodeLenient(signature);
        if (provided == null) {
            return false;
        }
        String expected = hmacSha256Base64(key, data);
        return MessageDigest.isEqual(Base64.getDecoder().decode(expected), provided);
    }

    /**
     * 计算 SHA-256 十六进制小写摘要。
     *
     * @param data 原始字节
     * @return 64 位十六进制串
     */
    public static String sha256Hex(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (Exception e) {
            throw new BizException(ErrorCodes.SYS_INTERNAL, "SHA-256 计算失败", e);
        }
    }

    /** 宽松解码签名：标准字符集失败后尝试 URL 安全字符集，仍失败返回 null。 */
    private static byte[] decodeLenient(String signature) {
        String normalized = signature.replaceAll("\\s+", "");
        try {
            return Base64.getDecoder().decode(normalized);
        } catch (IllegalArgumentException e) {
            try {
                return Base64.getUrlDecoder().decode(normalized);
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
    }
}
