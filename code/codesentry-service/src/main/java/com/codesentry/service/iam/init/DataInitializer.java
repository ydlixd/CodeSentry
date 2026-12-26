package com.codesentry.service.iam.init;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.codesentry.common.util.IdGen;
import com.codesentry.dao.entity.GateConfig;
import com.codesentry.dao.entity.RepoRepository;
import com.codesentry.dao.entity.ScanTask;
import com.codesentry.dao.entity.SysOrg;
import com.codesentry.dao.entity.SysProject;
import com.codesentry.dao.entity.SysProjectMember;
import com.codesentry.dao.entity.SysRole;
import com.codesentry.dao.entity.SysUser;
import com.codesentry.dao.entity.SysUserRole;
import com.codesentry.dao.mapper.GateConfigMapper;
import com.codesentry.dao.mapper.RepoRepositoryMapper;
import com.codesentry.dao.mapper.ScanTaskMapper;
import com.codesentry.dao.mapper.SysOrgMapper;
import com.codesentry.dao.mapper.SysProjectMapper;
import com.codesentry.dao.mapper.SysProjectMemberMapper;
import com.codesentry.dao.mapper.SysRoleMapper;
import com.codesentry.dao.mapper.SysUserMapper;
import com.codesentry.dao.mapper.SysUserRoleMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Paths;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 启动数据初始化器：幂等创建五类角色、管理员账号、演示组织/项目/仓库/任务与默认门禁配置。
 * <p>仅在 codesentry.init.enabled=true 时生效；重复启动不会重复插入，也不会覆盖已有口令。
 * 口令一律在应用侧用 BCryptPasswordEncoder 生成，初始化脚本中不写任何明文口令。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "codesentry.init", name = "enabled", havingValue = "true")
public class DataInitializer implements ApplicationRunner {

    /** 任务编号日期部分格式。 */
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");

    /** 演示项目标识，用作幂等判定键。 */
    private static final String DEMO_PROJECT_KEY = "pay-center";

    /** 演示项目名称。 */
    private static final String DEMO_PROJECT_NAME = "支付中台";

    /** 演示仓库名称。 */
    private static final String DEMO_REPO_NAME = "CodeSentry 源码";

    /** 演示任务名称。 */
    private static final String DEMO_TASK_NAME = "支付中台-全量扫描";

    /** 管理员登录名，可由配置覆盖。 */
    @Value("${codesentry.init.admin-username:admin}")
    private String adminUsername;

    /** 管理员初始口令；留空时首次初始化生成随机口令并打印。 */
    @Value("${codesentry.init.admin-password:}")
    private String adminPassword;

    /** 演示仓库本地目录；留空时使用当前工作目录。 */
    @Value("${codesentry.init.demo-repo-url:}")
    private String configuredDemoRepoUrl;

    /** 是否创建演示数据。 */
    @Value("${codesentry.init.demo-data:true}")
    private boolean demoData;

    private final SysRoleMapper roleMapper;
    private final SysUserMapper userMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysOrgMapper orgMapper;
    private final SysProjectMapper projectMapper;
    private final SysProjectMemberMapper projectMemberMapper;
    private final RepoRepositoryMapper repoMapper;
    private final ScanTaskMapper taskMapper;
    private final GateConfigMapper gateConfigMapper;
    private final PasswordEncoder passwordEncoder;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String PASSWORD_CHARS =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789@#%";

    /**
     * 启动后执行初始化，整体一个事务，失败即回滚并记录错误。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        List<SysRole> roles = ensureRoles();
        Long orgId = ensureRootOrg();
        SysUser admin = ensureAdmin();
        Long adminRoleId = adminRoleId(roles);
        ensureAdminRoleBinding(admin, adminRoleId);
        Long gateConfigId = ensureGateConfig();

        if (demoData) {
            SysProject project = ensureDemoProject(orgId, admin.getId(), gateConfigId);
            ensureMember(project.getId(), admin.getId());
            RepoRepository repo = ensureDemoRepo(project.getId());
            ensureDemoTask(project.getId(), repo);
            log.info("演示数据就绪 projectId={} repoId={}", project.getId(), repo.getId());
        }
        log.info("数据初始化完成：角色 {} 个，管理员 {}，演示数据 {}",
                roles.size(), adminUsername, demoData ? "已创建" : "未启用");
    }

    /**
     * 幂等创建五类内置角色，已存在则跳过。
     */
    private List<SysRole> ensureRoles() {
        ensureRole(new RoleSeed("SYS_ADMIN", "系统管理员", "ALL",
                "平台全部功能与数据，负责组织、用户、参数与引擎维护", "user:*,org:*,config:*,engine:*,audit:read", 1));
        ensureRole(new RoleSeed("RULE_ADMIN", "规则管理员", "RULE_ALL",
                "规则与规则集全量维护，问题只读，可审批名单与豁免",
                "rule:*,ruleset:*,exclusion:approve,issue:read", 2));
        ensureRole(new RoleSeed("PROJECT_OWNER", "项目负责人", "PROJECT",
                "所属项目的配置、任务、门禁与问题指派", "project:update,task:*,gate:config,issue:assign", 3));
        ensureRole(new RoleSeed("DEVELOPER", "研发人员", "PROJECT",
                "所属项目的只读问题、标记修复、复测与豁免申请",
                "issue:read,issue:mark_fixed,issue:retest,waiver:apply", 4));
        ensureRole(new RoleSeed("AUDITOR", "审计人员", "READ_ALL",
                "全量只读，负责结果审计与报表导出", "issue:read,report:*,audit:read,gate:read", 5));
        return roleMapper.selectList(new LambdaQueryWrapper<SysRole>().orderByAsc(SysRole::getSortNo));
    }

    /**
     * 幂等创建根组织，项目必须挂在组织下（sys_project.org_id 非空）。
     */
    private Long ensureRootOrg() {
        SysOrg root = orgMapper.selectOne(new LambdaQueryWrapper<SysOrg>()
                .eq(SysOrg::getParentId, 0L).orderByAsc(SysOrg::getId).last("limit 1"));
        if (root != null) {
            return root.getId();
        }
        SysOrg org = new SysOrg();
        org.setId(IdGen.nextId());
        org.setParentId(0L);
        org.setOrgCode("ROOT");
        org.setName("默认组织");
        org.setOrgPath("/");
        org.setOrgLevel(1);
        org.setSortNo(0);
        org.setStatus(1);
        org.setRemark("系统初始化自动创建");
        orgMapper.insert(org);
        log.info("创建根组织 orgId={}", org.getId());
        return org.getId();
    }

    /**
     * 幂等创建管理员账号，已存在则保留原口令不动。
     */
    private SysUser ensureAdmin() {
        SysUser exist = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, adminUsername).last("limit 1"));
        if (exist != null) {
            return exist;
        }
        LocalDateTime now = LocalDateTime.now();
        SysUser admin = new SysUser();
        admin.setId(IdGen.nextId());
        admin.setUsername(adminUsername);
        admin.setDisplayName("系统管理员");
        String effectivePassword = adminPassword == null ? "" : adminPassword.trim();
        boolean generated = effectivePassword.isEmpty();
        if (generated) {
            effectivePassword = randomPassword(20);
        } else if (effectivePassword.length() < 8) {
            throw new IllegalStateException("CS_ADMIN_PASSWORD 至少需要 8 位");
        }
        admin.setPasswordHash(passwordEncoder.encode(effectivePassword));
        admin.setEmail("admin@codesentry.local");
        admin.setSource("LOCAL");
        admin.setStatus(1);
        admin.setFailCount(0);
        admin.setTimezone("Asia/Shanghai");
        admin.setLocale("zh_CN");
        admin.setPwdUpdatedAt(now);
        admin.setRemark("系统初始化自动创建");
        userMapper.insert(admin);
        log.info("创建管理员账号 username={} userId={}", adminUsername, admin.getId());
        if (generated) {
            log.warn("首次初始化已创建管理员账号 {}，随机初始口令：{}；请登录后立即修改。",
                    adminUsername, effectivePassword);
        }
        return admin;
    }

    /**
     * 幂等为管理员绑定 SYS_ADMIN 角色，已有绑定则跳过。
     */
    private void ensureAdminRoleBinding(SysUser admin, Long adminRoleId) {
        Long count = userRoleMapper.selectCount(new LambdaQueryWrapper<SysUserRole>()
                .eq(SysUserRole::getUserId, admin.getId())
                .eq(SysUserRole::getRoleCode, "SYS_ADMIN"));
        if (count != null && count > 0) {
            return;
        }
        SysUserRole binding = new SysUserRole();
        binding.setId(IdGen.nextId());
        binding.setUserId(admin.getId());
        binding.setRoleId(adminRoleId);
        binding.setRoleCode("SYS_ADMIN");
        binding.setGrantedBy(admin.getId());
        binding.setGrantedAt(LocalDateTime.now());
        userRoleMapper.insert(binding);
        log.info("为管理员绑定 SYS_ADMIN 角色 userId={}", admin.getId());
    }

    /**
     * 幂等创建默认门禁配置：严重/高危存在即阻断、中危告警、超时判定 NOT_READY。
     * <p>库中已存在全局默认配置（is_default=1，由 Flyway 脚本初始化）时直接复用。</p>
     */
    private Long ensureGateConfig() {
        GateConfig exist = gateConfigMapper.selectOne(new LambdaQueryWrapper<GateConfig>()
                .eq(GateConfig::getIsDefault, 1).last("limit 1"));
        if (exist != null) {
            return exist.getId();
        }
        GateConfig gate = new GateConfig();
        gate.setId(IdGen.nextId());
        gate.setName("GATE-DEFAULT");
        gate.setProjectId(null);
        gate.setBlockCritical(1);
        gate.setBlockHigh(1);
        gate.setEnableHighWarn(0);
        gate.setWarnMedium(1);
        gate.setBaselineIgnore(1);
        gate.setTimeoutSeconds(300);
        gate.setMaxNewCritical(0);
        gate.setMaxNewHigh(0);
        gate.setIsDefault(1);
        gateConfigMapper.insert(gate);
        log.info("创建默认门禁配置 gateConfigId={}", gate.getId());
        return gate.getId();
    }

    /**
     * 幂等创建演示项目「支付中台」。
     */
    private SysProject ensureDemoProject(Long orgId, Long ownerId, Long gateConfigId) {
        SysProject exist = projectMapper.selectOne(new LambdaQueryWrapper<SysProject>()
                .eq(SysProject::getProjectKey, DEMO_PROJECT_KEY).last("limit 1"));
        if (exist != null) {
            return exist;
        }
        SysProject project = new SysProject();
        project.setId(IdGen.nextId());
        project.setProjectKey(DEMO_PROJECT_KEY);
        project.setName(DEMO_PROJECT_NAME);
        project.setDescription("演示项目：支付中台核心交易与对账服务");
        project.setOrgId(orgId);
        project.setOwnerId(ownerId);
        project.setGateConfigId(gateConfigId);
        project.setLanguageScope("JAVA,SQL");
        project.setStatus(1);
        project.setVersion(0);
        projectMapper.insert(project);
        log.info("创建演示项目 projectId={} key={}", project.getId(), DEMO_PROJECT_KEY);
        return project;
    }

    /**
     * 幂等创建演示仓库，协议标识 LOCAL 表示本地源码目录。
     */
    private RepoRepository ensureDemoRepo(Long projectId) {
        String repoUrl = demoRepoUrl();
        RepoRepository exist = repoMapper.selectOne(new LambdaQueryWrapper<RepoRepository>()
                .eq(RepoRepository::getProjectId, projectId)
                .eq(RepoRepository::getName, DEMO_REPO_NAME).last("limit 1"));
        if (exist != null) {
            return exist;
        }
        RepoRepository repo = new RepoRepository();
        repo.setId(IdGen.nextId());
        repo.setProjectId(projectId);
        repo.setName(DEMO_REPO_NAME);
        repo.setRepoUrl(repoUrl);
        repo.setProtocol("LOCAL");
        repo.setDefaultBranch("main");
        repo.setBranchPattern("main,release/*");
        repo.setLanguage("JAVA");
        repo.setSyncStatus("IDLE");
        repo.setAutoScan(1);
        repo.setStatus(1);
        repoMapper.insert(repo);
        log.info("创建演示仓库 repoId={} url={}", repo.getId(), repoUrl);
        return repo;
    }

    /** 演示仓库地址：优先配置，否则使用当前工作目录。 */
    private String demoRepoUrl() {
        String configured = configuredDemoRepoUrl == null ? "" : configuredDemoRepoUrl.trim();
        return configured.isEmpty()
                ? Paths.get(".").toAbsolutePath().normalize().toString()
                : configured;
    }

    private static String randomPassword(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(PASSWORD_CHARS.charAt(RANDOM.nextInt(PASSWORD_CHARS.length())));
        }
        return sb.toString();
    }

    /**
     * 幂等创建演示扫描任务（全量扫描，手动触发）。
     */
    private void ensureDemoTask(Long projectId, RepoRepository repo) {
        Long count = taskMapper.selectCount(new LambdaQueryWrapper<ScanTask>()
                .eq(ScanTask::getProjectId, projectId)
                .eq(ScanTask::getName, DEMO_TASK_NAME));
        if (count != null && count > 0) {
            return;
        }
        ScanTask task = new ScanTask();
        task.setId(IdGen.nextId());
        task.setTaskNo("T" + LocalDate.now().format(DAY) + "9001");
        task.setProjectId(projectId);
        task.setRepoId(repo.getId());
        task.setName(DEMO_TASK_NAME);
        task.setBranch(repo.getDefaultBranch());
        task.setScanScope("FULL");
        task.setTriggerType("MANUAL");
        task.setTimeoutSeconds(3600);
        task.setPriority(5);
        task.setEnabled(1);
        taskMapper.insert(task);
        log.info("创建演示任务 taskId={} taskNo={}", task.getId(), task.getTaskNo());
    }

    /**
     * 幂等保证管理员是演示项目的项目负责人成员。
     */
    private void ensureMember(Long projectId, Long userId) {
        Long count = projectMemberMapper.selectCount(new LambdaQueryWrapper<SysProjectMember>()
                .eq(SysProjectMember::getProjectId, projectId)
                .eq(SysProjectMember::getUserId, userId));
        if (count != null && count > 0) {
            return;
        }
        SysProjectMember member = new SysProjectMember();
        member.setId(IdGen.nextId());
        member.setProjectId(projectId);
        member.setUserId(userId);
        member.setRoleCode("PROJECT_OWNER");
        member.setDataScope("PROJECT");
        member.setJoinedAt(LocalDateTime.now());
        projectMemberMapper.insert(member);
    }

    /** 创建单个角色（不存在时）。 */
    private void ensureRole(RoleSeed seed) {
        Long count = roleMapper.selectCount(new LambdaQueryWrapper<SysRole>()
                .eq(SysRole::getRoleCode, seed.code()));
        if (count != null && count > 0) {
            return;
        }
        SysRole role = new SysRole();
        role.setId(IdGen.nextId());
        role.setRoleCode(seed.code());
        role.setName(seed.name());
        role.setDataScope(seed.dataScope());
        role.setRoleDesc(seed.description());
        role.setPermissions(seed.permissions());
        role.setBuiltin(1);
        role.setStatus(1);
        role.setSortNo(seed.sortNo());
        roleMapper.insert(role);
        log.info("创建内置角色 roleCode={}", seed.code());
    }

    /** 读取 SYS_ADMIN 角色主键。 */
    private Long adminRoleId(List<SysRole> roles) {
        return roles.stream()
                .filter(role -> "SYS_ADMIN".equals(role.getRoleCode()))
                .map(SysRole::getId)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("SYS_ADMIN 角色初始化失败"));
    }

    /** 角色种子数据。 */
    private record RoleSeed(String code, String name, String dataScope, String description, String permissions,
                            int sortNo) {
    }
}
