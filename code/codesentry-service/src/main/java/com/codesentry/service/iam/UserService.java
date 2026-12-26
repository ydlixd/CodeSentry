package com.codesentry.service.iam;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codesentry.common.api.PageQuery;
import com.codesentry.common.api.PageResult;
import com.codesentry.common.enums.Enums;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.security.UserContext;
import com.codesentry.common.util.IdGen;
import com.codesentry.dao.entity.SysRole;
import com.codesentry.dao.entity.SysUser;
import com.codesentry.dao.entity.SysUserPref;
import com.codesentry.dao.entity.SysUserRole;
import com.codesentry.dao.mapper.SysRoleMapper;
import com.codesentry.dao.mapper.SysUserMapper;
import com.codesentry.dao.mapper.SysUserPrefMapper;
import com.codesentry.dao.mapper.SysUserRoleMapper;
import com.codesentry.service.iam.support.AuditLogWriter;
import com.codesentry.service.iam.support.Pages;
import com.codesentry.service.iam.support.RelationStore;
import com.codesentry.service.iam.view.PreferenceView;
import com.codesentry.service.iam.view.RoleView;
import com.codesentry.service.iam.view.UserView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 用户与权限服务：用户增删改查、启用停用、角色绑定、角色查询与界面偏好读写。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    /** 账号启用状态。 */
    private static final int STATUS_ENABLED = 1;

    /** 账号停用状态。 */
    private static final int STATUS_DISABLED = 0;

    /** 系统管理员角色码。 */
    private static final String SYS_ADMIN = "SYS_ADMIN";

    /** 口令最小长度。 */
    private static final int MIN_PASSWORD_LENGTH = 8;

    /** 项目内允许的成员角色码，与 sys_role 内置角色保持一致。 */
    private static final Set<String> MEMBER_ROLE_CODES = Set.of("SYS_ADMIN", "RULE_ADMIN", "PROJECT_OWNER",
            "DEVELOPER", "AUDITOR");

    /** 登录名规则：3-64 位字母、数字、点、中划线、下划线。 */
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[A-Za-z0-9._-]{3,64}$");

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysUserPrefMapper userPrefMapper;
    private final RelationStore relationStore;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogWriter auditLogWriter;

    /**
     * 分页查询用户，支持登录名/显示名关键字与角色过滤。
     *
     * @param query    分页参数
     * @param roleCode 角色码，为空不过滤
     */
    public PageResult<UserView> list(PageQuery query, String roleCode) {
        Page<SysUser> page = Pages.of(query);
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<>();
        String keyword = query == null ? null : query.getKeyword();
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(SysUser::getUsername, kw).or().like(SysUser::getDisplayName, kw));
        }
        if (roleCode != null && !roleCode.isBlank()) {
            List<Long> userIds = userIdsOfRole(roleCode.trim());
            if (userIds.isEmpty()) {
                return Pages.empty(query);
            }
            wrapper.in(SysUser::getId, userIds);
        }
        wrapper.orderByDesc(SysUser::getCreatedAt);
        userMapper.selectPage(page, wrapper);
        Map<Long, List<String>> roleMap = roleCodesOf(page.getRecords().stream().map(SysUser::getId).toList());
        return Pages.toResult(page, user -> UserView.of(user, roleMap.get(user.getId())));
    }

    /**
     * 新建用户：校验登录名唯一与口令强度，写入 BCrypt 哈希并绑定角色。
     */
    @Transactional(rollbackFor = Exception.class)
    public UserView create(SysUser entity, String rawPassword, List<String> roleCodes) {
        requireAdmin();
        String username = entity.getUsername() == null ? "" : entity.getUsername().trim();
        if (!USERNAME_PATTERN.matcher(username).matches()) {
            throw BizException.invalid("登录名需为 3-64 位字母、数字、点、中划线或下划线");
        }
        Long exists = userMapper.selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username));
        if (exists != null && exists > 0) {
            throw new BizException(ErrorCodes.IAM_USER_EXISTS, "登录名已存在：" + username);
        }
        validatePassword(rawPassword);
        String displayName = entity.getDisplayName() == null || entity.getDisplayName().isBlank()
                ? username : entity.getDisplayName().trim();
        LocalDateTime now = LocalDateTime.now();
        entity.setId(IdGen.nextId());
        entity.setUsername(username);
        entity.setDisplayName(displayName);
        entity.setPasswordHash(passwordEncoder.encode(rawPassword));
        entity.setSource(entity.getSource() == null ? "LOCAL" : entity.getSource());
        entity.setStatus(STATUS_ENABLED);
        entity.setFailCount(0);
        entity.setTimezone(entity.getTimezone() == null ? "Asia/Shanghai" : entity.getTimezone());
        entity.setLocale(entity.getLocale() == null ? "zh_CN" : entity.getLocale());
        entity.setPwdUpdatedAt(now);
        userMapper.insert(entity);

        List<SysRole> roles = resolveRoles(roleCodes);
        bindRoles(entity.getId(), roles);
        auditLogWriter.record("IAM", "USER_CREATE", "SYS_USER", String.valueOf(entity.getId()), "SUCCESS",
                Map.of("username", username, "roles", roleCodesOf(entity.getId())));
        return UserView.of(userMapper.selectById(entity.getId()), roleCodesOf(entity.getId()));
    }

    /**
     * 修改用户基础信息：仅允许显示名、邮箱、手机号、组织、时区、语言与备注，登录名不可改。
     */
    @Transactional(rollbackFor = Exception.class)
    public UserView update(Long id, SysUser patch) {
        requireAdmin();
        SysUser user = requireUser(id);
        if (patch.getDisplayName() != null) {
            user.setDisplayName(patch.getDisplayName().trim());
        }
        if (patch.getEmail() != null) {
            user.setEmail(patch.getEmail().trim());
        }
        if (patch.getPhone() != null) {
            user.setPhone(patch.getPhone().trim());
        }
        if (patch.getOrgId() != null) {
            user.setOrgId(patch.getOrgId());
        }
        if (patch.getTimezone() != null) {
            user.setTimezone(patch.getTimezone());
        }
        if (patch.getLocale() != null) {
            user.setLocale(patch.getLocale());
        }
        if (patch.getRemark() != null) {
            user.setRemark(patch.getRemark());
        }
        userMapper.updateById(user);
        auditLogWriter.record("IAM", "USER_UPDATE", "SYS_USER", String.valueOf(id), "SUCCESS",
                Map.of("displayName", user.getDisplayName()));
        return UserView.of(user, roleCodesOf(id));
    }

    /**
     * 停用用户：同时解除锁定状态，避免再次启用后仍处于锁定。
     */
    @Transactional(rollbackFor = Exception.class)
    public UserView disable(Long id) {
        requireAdmin();
        if (UserContext.currentUserId().equals(id)) {
            throw BizException.invalid("不允许停用当前登录账号");
        }
        SysUser user = requireUser(id);
        user.setStatus(STATUS_DISABLED);
        user.setLockedUntil(null);
        user.setFailCount(0);
        userMapper.updateById(user);
        auditLogWriter.record("IAM", "USER_DISABLE", "SYS_USER", String.valueOf(id), "SUCCESS", null);
        return UserView.of(user, roleCodesOf(id));
    }

    /**
     * 启用用户：恢复登录能力并清零失败计数。
     */
    @Transactional(rollbackFor = Exception.class)
    public UserView enable(Long id) {
        requireAdmin();
        SysUser user = requireUser(id);
        user.setStatus(STATUS_ENABLED);
        user.setLockedUntil(null);
        user.setFailCount(0);
        userMapper.updateById(user);
        auditLogWriter.record("IAM", "USER_ENABLE", "SYS_USER", String.valueOf(id), "SUCCESS", null);
        return UserView.of(user, roleCodesOf(id));
    }

    /**
     * 整体替换用户角色，禁止移除最后一个系统管理员。
     */
    @Transactional(rollbackFor = Exception.class)
    public UserView updateRoles(Long id, List<String> roleCodes) {
        requireAdmin();
        SysUser user = requireUser(id);
        List<SysRole> roles = resolveRoles(roleCodes);
        boolean keepsAdmin = roles.stream().anyMatch(r -> SYS_ADMIN.equals(r.getRoleCode()));
        if (!keepsAdmin && isLastAdmin(id)) {
            throw new BizException(ErrorCodes.IAM_ROLE_INVALID, "不能移除最后一个系统管理员的角色");
        }
        bindRoles(id, roles);
        List<String> codes = roles.stream().map(SysRole::getRoleCode).toList();
        auditLogWriter.record("IAM", "USER_ROLE_UPDATE", "SYS_USER", String.valueOf(id), "SUCCESS",
                Map.of("roles", codes));
        return UserView.of(user, codes);
    }

    /**
     * 分页查询五类内置角色，支持角色码/名称关键字过滤。
     */
    public PageResult<RoleView> listRoles(PageQuery query) {
        Page<SysRole> page = Pages.of(query);
        LambdaQueryWrapper<SysRole> wrapper = new LambdaQueryWrapper<>();
        String keyword = query == null ? null : query.getKeyword();
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(SysRole::getRoleCode, kw).or().like(SysRole::getName, kw));
        }
        wrapper.orderByAsc(SysRole::getSortNo);
        roleMapper.selectPage(page, wrapper);
        return Pages.toResult(page, RoleView::of);
    }

    /**
     * 读取当前登录用户信息（含角色），用于 /auth/me。
     */
    public UserView currentUser() {
        SysUser user = requireUser(UserContext.currentUserId());
        return UserView.of(user, roleCodesOf(user.getId()));
    }

    /**
     * 读取当前登录用户的界面偏好，无记录时返回系统默认值。
     */
    public PreferenceView getPreferences() {
        Long userId = UserContext.currentUserId();
        SysUserPref pref = userPrefMapper.selectOne(
                new LambdaQueryWrapper<SysUserPref>().eq(SysUserPref::getUserId, userId).last("limit 1"));
        return pref == null ? PreferenceView.defaults(userId) : PreferenceView.of(pref, userId);
    }

    /**
     * 保存当前登录用户的界面偏好，无记录时插入、有记录时更新。
     */
    @Transactional(rollbackFor = Exception.class)
    public PreferenceView updatePreferences(SysUserPref patch) {
        Long userId = UserContext.currentUserId();
        validatePreference(patch);
        SysUserPref exist = userPrefMapper.selectOne(
                new LambdaQueryWrapper<SysUserPref>().eq(SysUserPref::getUserId, userId).last("limit 1"));
        if (exist == null) {
            SysUserPref pref = new SysUserPref();
            pref.setId(IdGen.nextId());
            pref.setUserId(userId);
            pref.setThemeMode(patch.getThemeMode() == null ? Enums.ThemeMode.LIGHT.name() : patch.getThemeMode());
            pref.setThemeColor(patch.getThemeColor() == null ? Enums.ThemeColor.BLUE.name() : patch.getThemeColor());
            pref.setTimezone(patch.getTimezone() == null ? "Asia/Shanghai" : patch.getTimezone());
            pref.setShowClock(patch.getShowClock() == null ? 1 : patch.getShowClock());
            pref.setPageSize(patch.getPageSize() == null ? 20 : patch.getPageSize());
            pref.setLanguage(patch.getLanguage() == null ? "zh_CN" : patch.getLanguage());
            userPrefMapper.insert(pref);
            return PreferenceView.of(pref, userId);
        }
        if (patch.getThemeMode() != null) {
            exist.setThemeMode(patch.getThemeMode());
        }
        if (patch.getThemeColor() != null) {
            exist.setThemeColor(patch.getThemeColor());
        }
        if (patch.getTimezone() != null) {
            exist.setTimezone(patch.getTimezone());
        }
        if (patch.getShowClock() != null) {
            exist.setShowClock(patch.getShowClock());
        }
        if (patch.getPageSize() != null) {
            exist.setPageSize(patch.getPageSize());
        }
        if (patch.getLanguage() != null) {
            exist.setLanguage(patch.getLanguage());
        }
        userPrefMapper.updateById(exist);
        return PreferenceView.of(exist, userId);
    }

    /**
     * 查询单个用户拥有的角色码，供登录与用户列表复用。
     */
    public List<String> roleCodesOf(Long userId) {
        if (userId == null) {
            return List.of();
        }
        return userRoleMapper.selectList(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, userId))
                .stream()
                .map(SysUserRole::getRoleCode)
                .filter(code -> code != null && !code.isBlank())
                .distinct()
                .toList();
    }

    /**
     * 批量查询用户角色码，避免用户列表逐行查询造成 N+1。
     */
    public Map<Long, List<String>> roleCodesOf(Collection<Long> userIds) {
        Map<Long, List<String>> result = new HashMap<>();
        if (userIds == null || userIds.isEmpty()) {
            return result;
        }
        List<SysUserRole> rows = userRoleMapper.selectList(
                new LambdaQueryWrapper<SysUserRole>().in(SysUserRole::getUserId, userIds));
        for (SysUserRole row : rows) {
            if (row.getRoleCode() == null || row.getRoleCode().isBlank()) {
                continue;
            }
            result.computeIfAbsent(row.getUserId(), k -> new ArrayList<>()).add(row.getRoleCode());
        }
        return result;
    }

    /**
     * 校验用户存在，不存在抛 CS-SYS-1002。
     */
    public SysUser requireUser(Long id) {
        if (id == null) {
            throw BizException.invalid("用户 ID 不能为空");
        }
        SysUser user = userMapper.selectById(id);
        if (user == null) {
            throw new BizException(ErrorCodes.SYS_NOT_FOUND, "用户不存在");
        }
        return user;
    }

    /** 仅允许系统管理员执行用户写操作。 */
    private void requireAdmin() {
        if (!UserContext.isAdmin()) {
            throw new BizException(ErrorCodes.SYS_FORBIDDEN, "需要系统管理员权限");
        }
    }

    /** 查询拥有指定角色码的用户 ID 列表。 */
    private List<Long> userIdsOfRole(String roleCode) {
        return userRoleMapper.selectList(
                        new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getRoleCode, roleCode))
                .stream()
                .map(SysUserRole::getUserId)
                .distinct()
                .toList();
    }

    /** 解析角色码为角色实体，任一角色码不存在即抛 CS-IAM-1006。 */
    private List<SysRole> resolveRoles(List<String> roleCodes) {
        if (roleCodes == null || roleCodes.isEmpty()) {
            return List.of();
        }
        Set<String> distinct = new LinkedHashSet<>();
        for (String code : roleCodes) {
            if (code != null && !code.isBlank()) {
                distinct.add(code.trim());
            }
        }
        List<SysRole> roles = roleMapper.selectList(
                new LambdaQueryWrapper<SysRole>().in(SysRole::getRoleCode, distinct));
        if (roles.size() != distinct.size()) {
            throw new BizException(ErrorCodes.IAM_ROLE_INVALID, "存在无效角色码：" + distinct);
        }
        for (SysRole role : roles) {
            if (role.getStatus() != null && role.getStatus() == 0) {
                throw new BizException(ErrorCodes.IAM_ROLE_INVALID, "角色已停用：" + role.getRoleCode());
            }
        }
        return roles;
    }

    /** 整体替换用户角色绑定：先物理清空旧关系，再写入新关系。 */
    private void bindRoles(Long userId, List<SysRole> roles) {
        relationStore.clearUserRoles(userId);
        LocalDateTime now = LocalDateTime.now();
        for (SysRole role : roles) {
            SysUserRole row = new SysUserRole();
            row.setId(IdGen.nextId());
            row.setUserId(userId);
            row.setRoleId(role.getId());
            row.setRoleCode(role.getRoleCode());
            row.setGrantedBy(UserContext.currentUserId());
            row.setGrantedAt(now);
            userRoleMapper.insert(row);
        }
    }

    /** 判断目标用户是否为最后一名系统管理员。 */
    private boolean isLastAdmin(Long userId) {
        if (!roleCodesOf(userId).contains(SYS_ADMIN)) {
            return false;
        }
        Long count = userRoleMapper.selectCount(
                new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getRoleCode, SYS_ADMIN));
        return count != null && count <= 1;
    }

    /** 口令强度校验：至少 8 位且同时包含字母与数字。 */
    private void validatePassword(String rawPassword) {
        boolean weak = rawPassword == null || rawPassword.length() < MIN_PASSWORD_LENGTH
                || rawPassword.chars().noneMatch(Character::isLetter)
                || rawPassword.chars().noneMatch(Character::isDigit);
        if (weak) {
            throw new BizException(ErrorCodes.IAM_PASSWORD_WEAK, "口令至少 8 位且同时包含字母与数字");
        }
    }

    /** 偏好字段取值校验：枚举与时区必须合法，页大小限定 10/20/50/100。 */
    private void validatePreference(SysUserPref patch) {
        if (patch.getThemeMode() != null
                && !Enums.ThemeMode.LIGHT.name().equalsIgnoreCase(patch.getThemeMode())
                && !Enums.ThemeMode.DARK.name().equalsIgnoreCase(patch.getThemeMode())
                && !Enums.ThemeMode.AUTO.name().equalsIgnoreCase(patch.getThemeMode())) {
            throw BizException.invalid("themeMode 仅支持 LIGHT/DARK/AUTO");
        }
        if (patch.getThemeColor() != null) {
            String color = patch.getThemeColor().toUpperCase();
            boolean valid = false;
            for (Enums.ThemeColor item : Enums.ThemeColor.values()) {
                if (item.name().equals(color)) {
                    valid = true;
                    break;
                }
            }
            if (!valid) {
                throw BizException.invalid("themeColor 取值不合法");
            }
        }
        if (patch.getTimezone() != null) {
            try {
                ZoneId.of(patch.getTimezone());
            } catch (RuntimeException e) {
                throw BizException.invalid("timezone 不是合法的 IANA 时区：" + patch.getTimezone());
            }
        }
        if (patch.getPageSize() != null && patch.getPageSize() != 10 && patch.getPageSize() != 20
                && patch.getPageSize() != 50 && patch.getPageSize() != 100) {
            throw BizException.invalid("pageSize 仅支持 10/20/50/100");
        }
    }

    /**
     * 判断角色码是否为合法的项目成员角色，供项目成员维护复用。
     */
    public boolean isValidMemberRole(String roleCode) {
        return roleCode != null && MEMBER_ROLE_CODES.contains(roleCode);
    }
}
