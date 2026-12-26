package com.codesentry.service.iam.support;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.codesentry.dao.entity.SysUser;
import com.codesentry.dao.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 登录失败记录器：登录失败要抛异常结束流程，若与登录方法共用同一事务会被回滚，
 * 导致 fail_count 与审计日志丢失。这里用 REQUIRES_NEW 独立事务先落库再抛错。
 */
@Component
@RequiredArgsConstructor
public class LoginFailureRecorder {

    private final SysUserMapper userMapper;
    private final AuditLogWriter auditLogWriter;

    /**
     * 更新失败计数与锁定状态，并写一条失败审计。
     *
     * @param userId      用户 ID
     * @param username    提交的登录名
     * @param failCount   累计失败次数
     * @param status      需要变更的账号状态，为空表示不变更
     * @param lockedUntil 锁定截止时间，为空表示不变更
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void recordFailure(Long userId, String username, int failCount, Integer status,
                              LocalDateTime lockedUntil) {
        LambdaUpdateWrapper<SysUser> update = new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, userId)
                .set(SysUser::getFailCount, failCount);
        if (status != null) {
            update.set(SysUser::getStatus, status);
        }
        if (lockedUntil != null) {
            update.set(SysUser::getLockedUntil, lockedUntil);
        }
        userMapper.update(null, update);
        auditLogWriter.record("IAM", "LOGIN_FAILED", "SYS_USER", String.valueOf(userId), "FAILED",
                Map.of("failCount", failCount), "口令错误", userId, username);
    }

    /**
     * 账号不存在时只写审计，避免暴露账号是否存在。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void recordUnknownUser(String username) {
        auditLogWriter.record("IAM", "LOGIN_FAILED", "SYS_USER", null, "FAILED", null,
                "账号不存在", null, username);
    }
}
