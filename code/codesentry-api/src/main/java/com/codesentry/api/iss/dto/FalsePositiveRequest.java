package com.codesentry.api.iss.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 标记误报请求：理由不少于 10 字。
 */
@Data
public class FalsePositiveRequest {

    /** 误报理由。 */
    @NotBlank(message = "误报理由不能为空")
    @Size(min = 10, max = 500, message = "误报理由需 10-500 字")
    private String reason;
}
