package com.codesentry.service.iam;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.dao.entity.SysUser;
import com.codesentry.dao.mapper.SysUserMapper;
import com.codesentry.service.iam.support.AuditLogWriter;
import com.codesentry.service.iam.support.LoginFailureRecorder;
import com.codesentry.service.iam.view.AuthView;
import com.codesentry.service.iam.view.UserView;
import com.codesentry.service.security.JwtService;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 认证服务：登录（含失败锁定）、令牌刷新、当前用户信息读取。
 * <p>登录失败策略：连续失败 5 次锁定 10 分钟，锁定信息记录在 sys_user.fail_count 与
 * sys_user.locked_until，账号状态列同步置为 2（锁定），锁定到期后允许再次尝试。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    /** 触发锁定的连续失败次数。 */
    private static final int MAX_FAIL_COUNT = 5;

    /** 锁定时长（分钟）。 */
    private static final long LOCK_MINUTES = 10L;

    /** 账号启用。 */
    private static final int STATUS_ENABLED = 1;

    /** 账号停用。 */
    private static final int STATUS_DISABLED = 0;

    /** 账号锁定。 */
    private static final int STATUS_LOCKED = 2;

    private final SysUserMapper userMapper;
    private final UserService userService;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogWriter auditLogWriter;
    private final LoginFailureRecorder loginFailureRecorder;

    /**
     * 账号口令登录，成功后签发 accessToken 与 refreshToken。
     *
     * @param username    登录名
     * @param password    明文口令
     * @param captchaCode 图形验证码，可为空
     */
    @Transactional(rollbackFor = Exception.class)
    public AuthView login(String username, String password, String captchaCode) {
        if (username == null || username.isBlank() || password == null || password.isEmpty()) {
            throw new BizException(ErrorCodes.IAM_LOGIN_FAILED, "用户名或口令不能为空");
        }
        // 图形验证码由前端/网关校验，本次范围内未实现验证码服务，
        // 这里仅在传值时做格式兜底校验，为空表示未启用验证码。
        if (captchaCode != null && !captchaCode.isBlank() && captchaCode.trim().length() < 4) {
            throw BizException.invalid("验证码格式不正确");
        }
        SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username.trim()).last("limit 1"));
        if (user == null) {
            // 账号不存在同样记审计，但使用独立事务，避免随登录异常一起回滚
            loginFailureRecorder.recordUnknownUser(username.trim());
            throw new BizException(ErrorCodes.IAM_LOGIN_FAILED, "用户名或口令错误");
        }
        LocalDateTime now = LocalDateTime.now();
        if (user.getStatus() != null && user.getStatus() == STATUS_DISABLED) {
            throw new BizException(ErrorCodes.IAM_USER_DISABLED, "账号已停用，请联系系统管理员");
        }
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(now)) {
            long remainMinutes = Math.max(1L, Duration.between(now, user.getLockedUntil()).toMinutes());
            throw new BizException(ErrorCodes.IAM_LOGIN_FAILED, "账号已锁定，请 " + remainMinutes + " 分钟后再试");
        }
        if (user.getPasswordHash() == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
            recordFailure(user, username.trim());
            throw new BizException(ErrorCodes.IAM_LOGIN_FAILED, "用户名或口令错误");
        }
        user.setFailCount(0);
        user.setLockedUntil(null);
        if (user.getStatus() == null || user.getStatus() == STATUS_LOCKED) {
            user.setStatus(STATUS_ENABLED);
        }
        user.setLastLoginAt(now);
        userMapper.updateById(user);

        List<String> roles = userService.roleCodesOf(user.getId());
        String accessToken = jwtService.issueAccessToken(user.getId(), user.getUsername(),
                user.getDisplayName(), Set.copyOf(roles));
        String refreshToken = jwtService.issueRefreshToken(user.getId());
        auditLogWriter.record("IAM", "LOGIN_SUCCESS", "SYS_USER", String.valueOf(user.getId()), "SUCCESS",
                Map.of("username", user.getUsername(), "roles", roles), null,
                user.getId(), user.getUsername());
        log.info("用户登录成功 userId={} username={}", user.getId(), user.getUsername());
        return AuthView.of(accessToken, refreshToken, jwtService.accessTtlSeconds(),
                UserView.of(user, roles));
    }

    /**
     * 用 refreshToken 换取新的 accessToken；refreshToken 本身不轮换。
     */
    public AuthView refresh(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new BizException(ErrorCodes.IAM_TOKEN_INVALID, "refreshToken 不能为空");
        }
        Claims claims = jwtService.parse(refreshToken);
        if (!"refresh".equals(String.valueOf(claims.get("typ")))) {
            throw new BizException(ErrorCodes.IAM_TOKEN_INVALID, "令牌类型不是 refreshToken");
        }
        Long userId;
        try {
            userId = Long.valueOf(claims.getSubject());
        } catch (NumberFormatException e) {
            throw new BizException(ErrorCodes.IAM_TOKEN_INVALID, "令牌主体不合法");
        }
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ErrorCodes.IAM_TOKEN_INVALID, "用户不存在或已删除");
        }
        if (user.getStatus() != null && user.getStatus() == STATUS_DISABLED) {
            throw new BizException(ErrorCodes.IAM_USER_DISABLED, "账号已停用，请联系系统管理员");
        }
        List<String> roles = userService.roleCodesOf(userId);
        String accessToken = jwtService.issueAccessToken(user.getId(), user.getUsername(),
                user.getDisplayName(), Set.copyOf(roles));
        return AuthView.of(accessToken, refreshToken, jwtService.accessTtlSeconds(), null);
    }

    /**
     * 读取当前登录用户与角色。
     */
    public UserView me() {
        return userService.currentUser();
    }

    /** 登录失败计数 +1，达到阈值写入锁定状态（独立事务，保证异常前落库）。 */
    private void recordFailure(SysUser user, String submittedUsername) {
        int fails = (user.getFailCount() == null ? 0 : user.getFailCount()) + 1;
        Integer newStatus = null;
        LocalDateTime lockedUntil = null;
        if (fails >= MAX_FAIL_COUNT) {
            fails = MAX_FAIL_COUNT;
            newStatus = STATUS_LOCKED;
            lockedUntil = LocalDateTime.now().plusMinutes(LOCK_MINUTES);
        }
        loginFailureRecorder.recordFailure(user.getId(), submittedUsername, fails, newStatus, lockedUntil);
    }
}
