package com.codesentry.engine.builtin;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * 哈希工具：提供 SHA-256 十六进制摘要与 64 位 SimHash，用于指纹与相似度统计。
 */
public final class Hashing {

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private Hashing() {
    }

    /** 计算 SHA-256 十六进制小写摘要。 */
    public static String sha256Hex(String text) {
        if (text == null) {
            return sha256Hex("");
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            char[] out = new char[hash.length * 2];
            for (int i = 0; i < hash.length; i++) {
                int v = hash[i] & 0xFF;
                out[i * 2] = HEX[v >>> 4];
                out[i * 2 + 1] = HEX[v & 0x0F];
            }
            return new String(out);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 算法不可用", e);
        }
    }

    /** 计算 64 位 SimHash：按词切分，逐位累加权重后取符号位。 */
    public static long simhash64(String text) {
        if (text == null || text.isBlank()) {
            return 0L;
        }
        int[] vector = new int[64];
        String[] tokens = text.toLowerCase().split("[^\\p{L}\\p{N}_]+");
        for (String token : tokens) {
            if (token.isEmpty()) {
                continue;
            }
            long hash = fnv1a64(token);
            for (int bit = 0; bit < 64; bit++) {
                vector[bit] += ((hash >>> bit) & 1L) == 1L ? 1 : -1;
            }
        }
        long result = 0L;
        for (int bit = 0; bit < 64; bit++) {
            if (vector[bit] > 0) {
                result |= (1L << bit);
            }
        }
        return result;
    }

    /** FNV-1a 64 位哈希，作为 SimHash 的逐词散列。 */
    private static long fnv1a64(String token) {
        long hash = 0xcbf29ce484222325L;
        for (int i = 0; i < token.length(); i++) {
            hash ^= token.charAt(i);
            hash *= 0x100000001b3L;
        }
        return hash;
    }
}
