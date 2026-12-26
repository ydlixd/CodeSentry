package com.codesentry.api.res.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 创建结果级名单请求：类型 WHITE/BLACK、范围 ISSUE/FINGERPRINT/FILE/RULE，
 * 理由不少于 10 字，有效期由业务层校验不超过 365 天。
 */
public record CreateExclusionRequest(
        @NotNull(message = "项目不能为空") Long projectId,
        @NotBlank(message = "名单类型不能为空") String type,
        @NotBlank(message = "匹配范围不能为空") String scope,
        @NotBlank(message = "目标值不能为空") String targetRef,
        @NotBlank(message = "申请理由不能为空") @Size(min = 10, message = "申请理由不少于 10 个字符") String reason,
        String validFrom,
        String validTo) {
}
