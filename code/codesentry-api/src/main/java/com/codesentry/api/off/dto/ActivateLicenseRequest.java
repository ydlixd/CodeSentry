package com.codesentry.api.off.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 离线许可激活请求。
 *
 * @param licenseText Base64 编码的许可 JSON（{subject, repoLimit, features, notBefore, notAfter, fingerprint}）
 * @param signature   Base64 编码的 HMAC-SHA256 签名，签名输入为解码后的 JSON 原始字节
 */
public record ActivateLicenseRequest(
        @NotBlank(message = "许可内容不能为空") String licenseText,
        @NotBlank(message = "许可签名不能为空") String signature) {
}
