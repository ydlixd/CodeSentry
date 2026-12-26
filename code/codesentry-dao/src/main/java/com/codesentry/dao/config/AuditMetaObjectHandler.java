package com.codesentry.dao.config;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.codesentry.common.security.UserContext;
import org.apache.ibatis.reflection.MetaObject;

import java.time.LocalDateTime;

/**
 * 审计字段自动填充处理器：插入时填充 created_by/created_at/updated_by/updated_at/deleted，
 * 更新时刷新 updated_by/updated_at。
 * <p>用户 ID 取自 {@link UserContext}；后台任务与初始化流程没有登录态时取匿名用户 0，
 * 保证字段非空且可区分「系统动作」，业务代码不得手工赋值。</p>
 */
public class AuditMetaObjectHandler implements MetaObjectHandler {

    /** 系统动作（定时任务、启动初始化）对应的操作人 ID。 */
    private static final Long SYSTEM_USER_ID = 0L;

    /** 逻辑删除标记的未删除值。 */
    private static final Integer NOT_DELETED = 0;

    @Override
    public void insertFill(MetaObject metaObject) {
        LocalDateTime now = LocalDateTime.now();
        Long userId = currentUserId();
        strictInsertFill(metaObject, "createdBy", Long.class, userId);
        strictInsertFill(metaObject, "createdAt", LocalDateTime.class, now);
        strictInsertFill(metaObject, "updatedBy", Long.class, userId);
        strictInsertFill(metaObject, "updatedAt", LocalDateTime.class, now);
        strictInsertFill(metaObject, "deleted", Integer.class, NOT_DELETED);
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        strictUpdateFill(metaObject, "updatedBy", Long.class, currentUserId());
        strictUpdateFill(metaObject, "updatedAt", LocalDateTime.class, LocalDateTime.now());
    }

    /**
     * 取当前登录用户 ID，无登录态时返回系统用户 ID。
     */
    private Long currentUserId() {
        Long userId = UserContext.currentUserId();
        return userId == null ? SYSTEM_USER_ID : userId;
    }
}
