package com.codesentry.common.security;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 当前登录用户上下文：由 JWT 过滤器写入，业务层与 Mapper 拦截器读取。
 *
 * <p>add by ydlixd 20261210 原问题：ThreadLocal 已是 private static final（本身无"每实例一份"问题），但存放的
 * {@link UserPrincipal} 直接引用了调用方传入的角色/项目集合，若上游复用或后续修改该集合，同一用户上下文会被并发改写；
 * 且 ThreadLocal 值必须在 finally 中 remove()，否则线程池复用会把上一个用户的身份带给下一个请求。
 * 现改为：角色与项目集合在构造时做不可变防御性拷贝，并明确 clear() 的调用约定（AuthContextFilter 已在 finally 中调用）。</p>
 */
public final class UserContext {

    /** 每线程一份的登录态；由 AuthContextFilter 写入并在 finally 中 {@link #clear()}，避免池化线程串号。 */
    private static final ThreadLocal<UserPrincipal> HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    public static void set(UserPrincipal principal) {
        HOLDER.set(principal);
    }

    public static UserPrincipal current() {
        UserPrincipal p = HOLDER.get();
        return p == null ? UserPrincipal.anonymous() : p;
    }

    public static Long currentUserId() {
        return current().getId();
    }

    public static String currentUsername() {
        return current().getUsername();
    }

    public static boolean hasRole(String role) {
        return current().getRoles().contains(role);
    }

    public static boolean isAdmin() {
        return hasRole("SYS_ADMIN");
    }

    public static boolean isAuditor() {
        return hasRole("AUDITOR");
    }

    public static void clear() {
        HOLDER.remove();
    }

    public static final class UserPrincipal {

        private final Long id;
        private final String username;
        private final String displayName;
        private final Set<String> roles;
        private final Set<Long> projectIds;

        public UserPrincipal(Long id, String username, String displayName,
                             Set<String> roles, Set<Long> projectIds) {
            this.id = id;
            this.username = username;
            this.displayName = displayName;
            // add by ydlixd 20261210 原问题：直接持有调用方集合引用，上游复用或修改会串改登录上下文；现改为：不可变防御性拷贝，保证一个 principal 发布后只读
            this.roles = roles == null || roles.isEmpty()
                    ? Collections.emptySet()
                    : Collections.unmodifiableSet(new LinkedHashSet<>(roles));
            this.projectIds = projectIds == null || projectIds.isEmpty()
                    ? Collections.emptySet()
                    : Collections.unmodifiableSet(new LinkedHashSet<>(projectIds));
        }

        public static UserPrincipal anonymous() {
            return new UserPrincipal(0L, "anonymous", "匿名", Collections.emptySet(), Collections.emptySet());
        }

        public Long getId() {
            return id;
        }

        public String getUsername() {
            return username;
        }

        public String getDisplayName() {
            return displayName;
        }

        public Set<String> getRoles() {
            return roles;
        }

        public Set<Long> getProjectIds() {
            return projectIds;
        }
    }
}
