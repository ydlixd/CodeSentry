package com.codesentry.api.iam.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 刷新令牌请求。
 */
@Data
public class RefreshRequest {

    /** 登录时下发的刷新令牌。 */
    @NotBlank(message = "refreshToken 不能为空")
    private String refreshToken;
}
