package com.codesentry.api.off.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 离线包导入请求。
 *
 * @param packageType  包类型 RULE/VULN
 * @param fileName     原始文件名
 * @param version      包版本
 * @param contentBase64 Base64 编码的包内容
 * @param sha256       调用方声明的 SHA-256 十六进制摘要（小写，大小写不敏感比较）
 * @param signature    Base64 编码的 HMAC-SHA256 签名，签名输入为解码后的包内容字节
 */
public record ImportPackageRequest(
        @NotBlank(message = "包类型不能为空") String packageType,
        @NotBlank(message = "文件名不能为空") String fileName,
        @NotBlank(message = "包版本不能为空") String version,
        @NotBlank(message = "包内容不能为空") String contentBase64,
        @NotBlank(message = "内容摘要不能为空") String sha256,
        @NotBlank(message = "包签名不能为空") String signature) {
}
