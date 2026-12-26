package com.codesentry.service.iam;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codesentry.common.api.PageQuery;
import com.codesentry.common.api.PageResult;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.security.UserContext;
import com.codesentry.common.util.IdGen;
import com.codesentry.dao.entity.SysOrg;
import com.codesentry.dao.entity.SysProject;
import com.codesentry.dao.entity.SysProjectMember;
import com.codesentry.dao.entity.SysUser;
import com.codesentry.dao.mapper.SysOrgMapper;
import com.codesentry.dao.mapper.SysProjectMapper;
import com.codesentry.dao.mapper.SysProjectMemberMapper;
import com.codesentry.dao.mapper.SysUserMapper;
import com.codesentry.service.iam.support.AuditLogWriter;
import com.codesentry.service.iam.support.Pages;
import com.codesentry.service.iam.support.RelationStore;
import com.codesentry.service.iam.view.ProjectMemberView;
import com.codesentry.service.iam.view.ProjectView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 项目服务：项目增删改查与项目成员维护，所有读写都受 {@link ProjectGuard} 数据范围约束。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectService {

    /** 项目标识规则：小写字母数字与中划线，2-32 位。 */
    private static final Pattern PROJECT_KEY_PATTERN = Pattern.compile("^[a-z0-9][a-z0-9-]{1,31}$");

    /** 项目成员数据范围取值。 */
    private static final Set<String> DATA_SCOPES = Set.of("PROJECT", "ALL", "READONLY");

    private static final int STATUS_ENABLED = 1;

    private final SysProjectMapper projectMapper;
    private final SysProjectMemberMapper memberMapper;
    private final SysOrgMapper orgMapper;
    private final SysUserMapper userMapper;
    private final ProjectGuard projectGuard;
    private final UserService userService;
    private final RelationStore relationStore;
    private final AuditLogWriter auditLogWriter;

    /**
     * 分页查询当前用户可见的项目，支持名称/标识关键字过滤。
     */
    public PageResult<ProjectView> list(PageQuery query) {
        Page<SysProject> page = Pages.of(query);
        LambdaQueryWrapper<SysProject> wrapper = new LambdaQueryWrapper<>();
        Set<Long> allowed = projectGuard.accessibleProjectIds();
        if (allowed != null) {
            if (allowed.isEmpty()) {
                return Pages.empty(query);
            }
            wrapper.in(SysProject::getId, allowed);
        }
        String keyword = query == null ? null : query.getKeyword();
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(SysProject::getName, kw).or().like(SysProject::getProjectKey, kw));
        }
        wrapper.orderByDesc(SysProject::getCreatedAt);
        projectMapper.selectPage(page, wrapper);
        Map<Long, String> ownerNames = ownerNames(page.getRecords());
        return Pages.toResult(page, project -> ProjectView.of(project, ownerNames.get(project.getOwnerId())));
    }

    /**
     * 新建项目：创建者自动成为项目负责人成员，未指定组织时挂到默认组织下。
     */
    @Transactional(rollbackFor = Exception.class)
    public ProjectView create(SysProject entity) {
        if (!UserContext.isAdmin() && !UserContext.hasRole(ProjectGuard.PROJECT_OWNER)) {
            throw new BizException(ErrorCodes.SYS_FORBIDDEN, "仅系统管理员或项目负责人可新建项目");
        }
        String projectKey = entity.getProjectKey() == null ? "" : entity.getProjectKey().trim().toLowerCase();
        if (!PROJECT_KEY_PATTERN.matcher(projectKey).matches()) {
            throw BizException.invalid("项目标识需为 2-32 位小写字母、数字或中划线");
        }
        if (entity.getName() == null || entity.getName().isBlank()) {
            throw BizException.invalid("项目名称不能为空");
        }
        Long exists = projectMapper.selectCount(new LambdaQueryWrapper<SysProject>()
                .eq(SysProject::getProjectKey, projectKey));
        if (exists != null && exists > 0) {
            throw new BizException(ErrorCodes.SYS_IDEMPOTENT_CONFLICT, "项目标识已存在：" + projectKey);
        }
        Long ownerId = entity.getOwnerId() == null ? UserContext.currentUserId() : entity.getOwnerId();
        userService.requireUser(ownerId);

        entity.setId(IdGen.nextId());
        entity.setProjectKey(projectKey);
        entity.setName(entity.getName().trim());
        entity.setOrgId(resolveOrgId(entity.getOrgId()));
        entity.setOwnerId(ownerId);
        entity.setStatus(entity.getStatus() == null ? STATUS_ENABLED : entity.getStatus());
        entity.setVersion(0);
        projectMapper.insert(entity);

        addMemberInternal(entity.getId(), ownerId, ProjectGuard.PROJECT_OWNER);
        auditLogWriter.record("IAM", "PROJECT_CREATE", "SYS_PROJECT", String.valueOf(entity.getId()), "SUCCESS",
                Map.of("projectKey", projectKey, "ownerId", ownerId));
        return ProjectView.of(entity, displayNameOf(ownerId));
    }

    /**
     * 读取项目详情，非本项目成员抛 CS-IAM-1003。
     */
    public ProjectView get(Long id) {
        SysProject project = requireProject(id);
        projectGuard.check(project.getId());
        return ProjectView.of(project, displayNameOf(project.getOwnerId()));
    }

    /**
     * 修改项目：仅系统管理员或项目负责人可执行，版本号自增用于乐观锁展示。
     */
    @Transactional(rollbackFor = Exception.class)
    public ProjectView update(Long id, SysProject patch) {
        SysProject project = requireProject(id);
        requireManage(project);
        if (patch.getName() != null) {
            if (patch.getName().isBlank()) {
                throw BizException.invalid("项目名称不能为空");
            }
            project.setName(patch.getName().trim());
        }
        if (patch.getDescription() != null) {
            project.setDescription(patch.getDescription());
        }
        if (patch.getOrgId() != null) {
            project.setOrgId(patch.getOrgId());
        }
        if (patch.getOwnerId() != null) {
            userService.requireUser(patch.getOwnerId());
            project.setOwnerId(patch.getOwnerId());
        }
        if (patch.getRuleSetId() != null) {
            project.setRuleSetId(patch.getRuleSetId());
        }
        if (patch.getGateConfigId() != null) {
            project.setGateConfigId(patch.getGateConfigId());
        }
        if (patch.getLanguageScope() != null) {
            project.setLanguageScope(patch.getLanguageScope());
        }
        if (patch.getStatus() != null) {
            project.setStatus(patch.getStatus());
        }
        project.setVersion(project.getVersion() == null ? 1 : project.getVersion() + 1);
        projectMapper.updateById(project);
        auditLogWriter.record("IAM", "PROJECT_UPDATE", "SYS_PROJECT", String.valueOf(id), "SUCCESS",
                Map.of("name", project.getName()));
        return ProjectView.of(project, displayNameOf(project.getOwnerId()));
    }

    /**
     * 删除项目（逻辑删除）并清理项目成员关系。
     */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        SysProject project = requireProject(id);
        requireManage(project);
        relationStore.clearProjectMembers(id);
        projectMapper.deleteById(id);
        auditLogWriter.record("IAM", "PROJECT_DELETE", "SYS_PROJECT", String.valueOf(id), "SUCCESS",
                Map.of("projectKey", project.getProjectKey()));
    }

    /**
     * 分页查询项目成员，支持按用户登录名/显示名关键字过滤。
     */
    public PageResult<ProjectMemberView> members(Long projectId, PageQuery query) {
        projectGuard.check(projectId);
        requireProject(projectId);
        Page<SysProjectMember> page = Pages.of(query);
        LambdaQueryWrapper<SysProjectMember> wrapper = new LambdaQueryWrapper<SysProjectMember>()
                .eq(SysProjectMember::getProjectId, projectId);
        String keyword = query == null ? null : query.getKeyword();
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            List<Long> userIds = userMapper.selectList(new LambdaQueryWrapper<SysUser>()
                            .like(SysUser::getUsername, kw).or().like(SysUser::getDisplayName, kw))
                    .stream().map(SysUser::getId).toList();
            if (userIds.isEmpty()) {
                return Pages.empty(query);
            }
            wrapper.in(SysProjectMember::getUserId, userIds);
        }
        wrapper.orderByAsc(SysProjectMember::getJoinedAt);
        memberMapper.selectPage(page, wrapper);
        Map<Long, SysUser> users = usersOf(page.getRecords().stream().map(SysProjectMember::getUserId).toList());
        return Pages.toResult(page, member -> ProjectMemberView.of(member, users.get(member.getUserId())));
    }

    /**
     * 新增项目成员，重复添加返回冲突错误。
     */
    @Transactional(rollbackFor = Exception.class)
    public ProjectMemberView addMember(Long projectId, Long userId, String roleCode, String dataScope) {
        projectGuard.check(projectId);
        SysProject project = requireProject(projectId);
        requireManage(project);
        userService.requireUser(userId);
        if (!userService.isValidMemberRole(roleCode)) {
            throw new BizException(ErrorCodes.IAM_ROLE_INVALID, "项目内角色取值不合法：" + roleCode);
        }
        Long exists = memberMapper.selectCount(new LambdaQueryWrapper<SysProjectMember>()
                .eq(SysProjectMember::getProjectId, projectId)
                .eq(SysProjectMember::getUserId, userId));
        if (exists != null && exists > 0) {
            throw new BizException(ErrorCodes.SYS_IDEMPOTENT_CONFLICT, "该用户已是项目成员");
        }
        SysProjectMember member = addMemberInternal(projectId, userId, roleCode);
        if (dataScope != null && !dataScope.isBlank()) {
            String scope = dataScope.trim().toUpperCase();
            if (!DATA_SCOPES.contains(scope)) {
                throw BizException.invalid("数据范围仅支持 PROJECT/ALL/READONLY");
            }
            member.setDataScope(scope);
            memberMapper.updateById(member);
        }
        auditLogWriter.record("IAM", "PROJECT_MEMBER_ADD", "SYS_PROJECT_MEMBER", String.valueOf(member.getId()),
                "SUCCESS", Map.of("projectId", projectId, "userId", userId, "roleCode", roleCode));
        return ProjectMemberView.of(member, userMapper.selectById(userId));
    }

    /**
     * 移除项目成员，项目负责人成员关系同样允许移除（由负责人自行管理）。
     */
    @Transactional(rollbackFor = Exception.class)
    public void removeMember(Long projectId, Long userId) {
        projectGuard.check(projectId);
        SysProject project = requireProject(projectId);
        requireManage(project);
        Long exists = memberMapper.selectCount(new LambdaQueryWrapper<SysProjectMember>()
                .eq(SysProjectMember::getProjectId, projectId)
                .eq(SysProjectMember::getUserId, userId));
        if (exists == null || exists == 0) {
            throw new BizException(ErrorCodes.SYS_NOT_FOUND, "该用户不是项目成员");
        }
        relationStore.removeProjectMember(projectId, userId);
        auditLogWriter.record("IAM", "PROJECT_MEMBER_REMOVE", "SYS_PROJECT", String.valueOf(projectId), "SUCCESS",
                Map.of("userId", userId));
    }

    /**
     * 内部新增成员，不重复校验权限，供建项目时自动加入负责人使用。
     */
    private SysProjectMember addMemberInternal(Long projectId, Long userId, String roleCode) {
        SysProjectMember member = new SysProjectMember();
        member.setId(IdGen.nextId());
        member.setProjectId(projectId);
        member.setUserId(userId);
        member.setRoleCode(roleCode);
        member.setDataScope("PROJECT");
        member.setJoinedAt(LocalDateTime.now());
        memberMapper.insert(member);
        return member;
    }

    /**
     * 校验项目存在，不存在抛 CS-SYS-1002。
     */
    public SysProject requireProject(Long id) {
        if (id == null) {
            throw BizException.invalid("项目 ID 不能为空");
        }
        SysProject project = projectMapper.selectById(id);
        if (project == null) {
            throw new BizException(ErrorCodes.SYS_NOT_FOUND, "项目不存在");
        }
        return project;
    }

    /** 校验当前用户可管理该项目：系统管理员、项目负责人或被授予 PROJECT_OWNER 的项目成员。 */
    private void requireManage(SysProject project) {
        projectGuard.check(project.getId());
        if (UserContext.isAdmin()) {
            return;
        }
        if (UserContext.currentUserId().equals(project.getOwnerId())) {
            return;
        }
        if (projectGuard.hasRoleInProject(project.getId(), ProjectGuard.PROJECT_OWNER)) {
            return;
        }
        throw new BizException(ErrorCodes.IAM_NO_PROJECT_ACCESS, "仅系统管理员或项目负责人可执行该操作");
    }

    /** 未指定组织时挂到根组织，根组织缺失则自动创建默认组织。 */
    private Long resolveOrgId(Long orgId) {
        if (orgId != null) {
            return orgId;
        }
        SysOrg root = orgMapper.selectOne(new LambdaQueryWrapper<SysOrg>()
                .eq(SysOrg::getParentId, 0L).orderByAsc(SysOrg::getId).last("limit 1"));
        if (root != null) {
            return root.getId();
        }
        SysOrg org = new SysOrg();
        org.setId(IdGen.nextId());
        org.setParentId(0L);
        org.setOrgCode("DEFAULT");
        org.setName("默认组织");
        org.setOrgPath("/");
        org.setOrgLevel(1);
        org.setSortNo(0);
        org.setStatus(STATUS_ENABLED);
        orgMapper.insert(org);
        log.info("项目创建时自动补齐默认组织 orgId={}", org.getId());
        return org.getId();
    }

    /** 批量读取负责人显示名，避免列表逐行查询。 */
    private Map<Long, String> ownerNames(List<SysProject> projects) {
        Map<Long, String> names = new HashMap<>();
        List<Long> ownerIds = projects.stream().map(SysProject::getOwnerId).filter(java.util.Objects::nonNull)
                .distinct().toList();
        if (ownerIds.isEmpty()) {
            return names;
        }
        for (SysUser user : userMapper.selectBatchIds(ownerIds)) {
            names.put(user.getId(), user.getDisplayName());
        }
        return names;
    }

    /** 批量读取成员用户实体。 */
    private Map<Long, SysUser> usersOf(List<Long> userIds) {
        Map<Long, SysUser> users = new HashMap<>();
        List<Long> distinct = new ArrayList<>(userIds.stream().distinct().toList());
        if (distinct.isEmpty()) {
            return users;
        }
        for (SysUser user : userMapper.selectBatchIds(distinct)) {
            users.put(user.getId(), user);
        }
        return users;
    }

    /** 读取单个用户显示名。 */
    private String displayNameOf(Long userId) {
        if (userId == null) {
            return null;
        }
        SysUser user = userMapper.selectById(userId);
        return user == null ? null : user.getDisplayName();
    }
}
