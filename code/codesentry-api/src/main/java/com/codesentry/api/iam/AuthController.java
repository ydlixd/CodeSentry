package com.codesentry.api.iam;

import com.codesentry.api.iam.dto.LoginRequest;
import com.codesentry.api.iam.dto.RefreshRequest;
import com.codesentry.common.api.ApiResponse;
import com.codesentry.service.iam.AuthService;
import com.codesentry.service.iam.view.AuthView;
import com.codesentry.service.iam.view.UserView;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证接口：登录、令牌刷新与当前用户信息。
 */
@Tag(name = "认证")
@RestController
@RequestMapping("/api/codesentry/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    /**
     * 账号口令登录，返回访问令牌与用户信息。
     */
    @PostMapping("/login")
    public ApiResponse<AuthView> login(@Valid @RequestBody LoginRequest request) {
        return ApiResponse.ok(authService.login(request.getUsername(), request.getPassword(),
                request.getCaptchaCode()));
    }

    /**
     * 用 refreshToken 换取新的 accessToken。
     */
    @PostMapping("/refresh")
    public ApiResponse<AuthView> refresh(@Valid @RequestBody RefreshRequest request) {
        return ApiResponse.ok(authService.refresh(request.getRefreshToken()));
    }

    /**
     * 当前登录用户与角色。
     */
    @GetMapping("/me")
    public ApiResponse<UserView> me() {
        return ApiResponse.ok(authService.me());
    }
}
