package com.codesentry.api.iam.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 登录请求：用户名 + 口令，图形验证码可选。
 */
@Data
public class LoginRequest {

    /** 登录名。 */
    @NotBlank(message = "用户名不能为空")
    private String username;

    /** 明文口令。 */
    @NotBlank(message = "口令不能为空")
    private String password;

    /** 图形验证码，可为空（未启用验证码时不传）。 */
    private String captchaCode;
}
