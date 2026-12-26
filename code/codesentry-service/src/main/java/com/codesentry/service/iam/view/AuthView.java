package com.codesentry.service.iam.view;

import lombok.Data;

/**
 * 认证响应视图：登录返回访问令牌、刷新令牌、有效期与用户信息。
 * <p>刷新接口复用同一结构，此时 user 为空，前端凭 accessToken 继续请求。</p>
 */
@Data
public class AuthView {

    private String accessToken;
    private String refreshToken;
    private String tokenType;
    private long expiresIn;
    private UserView user;

    /**
     * 构建认证响应。
     */
    public static AuthView of(String accessToken, String refreshToken, long expiresIn, UserView user) {
        AuthView view = new AuthView();
        view.setAccessToken(accessToken);
        view.setRefreshToken(refreshToken);
        view.setTokenType("Bearer");
        view.setExpiresIn(expiresIn);
        view.setUser(user);
        return view;
    }
}
