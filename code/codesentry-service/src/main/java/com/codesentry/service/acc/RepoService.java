package com.codesentry.service.acc;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codesentry.common.api.PageQuery;
import com.codesentry.common.api.PageResult;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.util.AesGcm;
import com.codesentry.common.util.IdGen;
import com.codesentry.dao.entity.RepoBranch;
import com.codesentry.dao.entity.RepoCredential;
import com.codesentry.dao.entity.RepoRepository;
import com.codesentry.dao.entity.RepoSyncLog;
import com.codesentry.dao.entity.ScanRun;
import com.codesentry.dao.entity.ScanTask;
import com.codesentry.dao.entity.SysProject;
import com.codesentry.dao.mapper.RepoBranchMapper;
import com.codesentry.dao.mapper.RepoCredentialMapper;
import com.codesentry.dao.mapper.RepoRepositoryMapper;
import com.codesentry.dao.mapper.ScanRunMapper;
import com.codesentry.dao.mapper.ScanTaskMapper;
import com.codesentry.dao.mapper.SysProjectMapper;
import com.codesentry.service.acc.view.BranchView;
import com.codesentry.service.acc.view.RepoTestView;
import com.codesentry.service.acc.view.RepoView;
import com.codesentry.service.acc.view.SyncResultView;
import com.codesentry.service.iam.ProjectGuard;
import com.codesentry.service.iam.support.AuditLogWriter;
import com.codesentry.service.iam.support.Pages;
import com.codesentry.service.security.SecurityKeyService;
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

/**
 * 仓库接入服务：仓库增删改查、连通性测试、分支同步与分支清单读取。
 * <p>凭证明文只在入参中出现一次，落库前用 AesGcm 加密，列表与详情只返回掩码。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RepoService {

    /** 仓库启用状态。 */
    private static final int STATUS_ENABLED = 1;

    /** 可携带凭证的鉴权方式。 */
    private static final Set<String> AUTH_TYPES = Set.of("PASSWORD", "SSH_KEY", "TOKEN");

    /** 仓库同步状态取值，用于列表的 status 过滤。 */
    private static final Set<String> SYNC_STATUSES = Set.of("IDLE", "SYNCING", "SUCCESS", "FAILED");

    private final SysProjectMapper projectMapper;
    private final RepoRepositoryMapper repoMapper;
    private final RepoCredentialMapper credentialMapper;
    private final RepoBranchMapper branchMapper;
    private final ScanTaskMapper taskMapper;
    private final ScanRunMapper runMapper;
    private final ProjectGuard projectGuard;
    private final RepoConnector repoConnector;
    private final RepoBranchSyncWriter syncWriter;
    private final AuditLogWriter auditLogWriter;
    private final SecurityKeyService securityKeys;

    /** 派生密钥缓存。 */
    private volatile byte[] credentialKeyCache;

    /**
     * 分页查询仓库，支持 projectId/keyword/status 过滤。
     *
     * @param query     分页参数（keyword 匹配仓库名与地址）
     * @param projectId 项目 ID，为空时按数据范围过滤
     * @param status    仓库状态（0/1）或同步状态（IDLE/SYNCING/SUCCESS/FAILED）
     */
    public PageResult<RepoView> list(PageQuery query, Long projectId, String status) {
        Page<RepoRepository> page = Pages.of(query);
        LambdaQueryWrapper<RepoRepository> wrapper = new LambdaQueryWrapper<>();
        if (projectId != null) {
            projectGuard.check(projectId);
            wrapper.eq(RepoRepository::getProjectId, projectId);
        } else {
            Set<Long> allowed = projectGuard.accessibleProjectIds();
            if (allowed != null) {
                if (allowed.isEmpty()) {
                    return Pages.empty(query);
                }
                wrapper.in(RepoRepository::getProjectId, allowed);
            }
        }
        String keyword = query == null ? null : query.getKeyword();
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(RepoRepository::getName, kw).or().like(RepoRepository::getRepoUrl, kw));
        }
        applyStatusFilter(wrapper, status);
        wrapper.orderByDesc(RepoRepository::getCreatedAt);
        repoMapper.selectPage(page, wrapper);
        Map<Long, SysProject> projects = projectsOf(page.getRecords());
        Map<Long, RepoCredential> credentials = credentialsOf(page.getRecords());
        return Pages.toResult(page, repo -> {
            SysProject project = projects.get(repo.getProjectId());
            RepoCredential credential = credentials.get(repo.getCredentialId());
            return RepoView.of(repo, project == null ? null : project.getName(),
                    credential == null ? null : credential.getAuthType(),
                    credential == null ? null : credential.getMaskValue());
        });
    }

    /**
     * 读取仓库详情，凭证只返回类型与掩码。
     */
    public RepoView get(Long id) {
        RepoRepository repo = requireRepo(id);
        projectGuard.check(repo.getProjectId());
        SysProject project = projectMapper.selectById(repo.getProjectId());
        RepoCredential credential = repo.getCredentialId() == null ? null
                : credentialMapper.selectById(repo.getCredentialId());
        return RepoView.of(repo, project == null ? null : project.getName(),
                credential == null ? null : credential.getAuthType(),
                credential == null ? null : credential.getMaskValue());
    }

    /**
     * 接入仓库：校验项目权限与地址唯一性，凭证加密落库。
     *
     * @param entity         仓库实体（repoUrl/name 等由接口 DTO 映射）
     * @param credentialName 凭证名称，可空
     * @param credentialType 凭证类型 NONE/PASSWORD/SSH_KEY/TOKEN，可空
     * @param credential     凭证明文，可空
     */
    @Transactional(rollbackFor = Exception.class)
    public RepoView create(RepoRepository entity, String credentialName, String credentialType, String credential) {
        Long projectId = entity.getProjectId();
        if (projectId == null) {
            throw BizException.invalid("项目 ID 不能为空");
        }
        projectGuard.check(projectId);
        SysProject project = projectMapper.selectById(projectId);
        if (project == null) {
            throw new BizException(ErrorCodes.SYS_NOT_FOUND, "项目不存在");
        }
        String repoUrl = entity.getRepoUrl() == null ? "" : entity.getRepoUrl().trim();
        if (repoUrl.isEmpty()) {
            throw BizException.invalid("仓库地址不能为空");
        }
        if (entity.getName() == null || entity.getName().isBlank()) {
            throw BizException.invalid("仓库名称不能为空");
        }
        Long exists = repoMapper.selectCount(new LambdaQueryWrapper<RepoRepository>()
                .eq(RepoRepository::getProjectId, projectId)
                .eq(RepoRepository::getRepoUrl, repoUrl));
        if (exists != null && exists > 0) {
            throw new BizException(ErrorCodes.ACC_REPO_DUPLICATED, "该项目下已存在相同地址的仓库");
        }
        entity.setId(IdGen.nextId());
        entity.setRepoUrl(repoUrl);
        entity.setName(entity.getName().trim());
        entity.setProtocol(repoConnector.protocolOf(repoUrl));
        entity.setDefaultBranch(entity.getDefaultBranch() == null || entity.getDefaultBranch().isBlank()
                ? "main" : entity.getDefaultBranch().trim());
        entity.setSyncStatus(RepoBranchSyncWriter.STATUS_IDLE);
        entity.setAutoScan(entity.getAutoScan() == null ? 1 : entity.getAutoScan());
        entity.setStatus(entity.getStatus() == null ? STATUS_ENABLED : entity.getStatus());
        if (entity.getWebhookSecret() != null && !entity.getWebhookSecret().isBlank()) {
            entity.setWebhookSecret(AesGcm.encrypt(key(), entity.getWebhookSecret().trim()));
        }
        Long credentialId = saveCredential(projectId, credentialName, credentialType, credential);
        if (credentialId != null) {
            entity.setCredentialId(credentialId);
        }
        repoMapper.insert(entity);
        auditLogWriter.record("ACC", "REPO_CREATE", "REPO_REPOSITORY", String.valueOf(entity.getId()), "SUCCESS",
                Map.of("projectId", projectId, "repoUrl", repoUrl));
        return RepoView.of(entity, project.getName(),
                credentialId == null ? null : authTypeOf(credentialType),
                credentialId == null ? null : AesGcm.mask(credential));
    }

    /**
     * 修改仓库：可换绑凭证、调整分支策略与启用状态，仓库地址变更需重新去重。
     */
    @Transactional(rollbackFor = Exception.class)
    public RepoView update(Long id, RepoRepository patch, String credentialName, String credentialType,
                           String credential) {
        RepoRepository repo = requireRepo(id);
        projectGuard.check(repo.getProjectId());
        if (patch.getName() != null) {
            if (patch.getName().isBlank()) {
                throw BizException.invalid("仓库名称不能为空");
            }
            repo.setName(patch.getName().trim());
        }
        if (patch.getRepoUrl() != null) {
            String repoUrl = patch.getRepoUrl().trim();
            if (repoUrl.isEmpty()) {
                throw BizException.invalid("仓库地址不能为空");
            }
            Long exists = repoMapper.selectCount(new LambdaQueryWrapper<RepoRepository>()
                    .eq(RepoRepository::getProjectId, repo.getProjectId())
                    .eq(RepoRepository::getRepoUrl, repoUrl)
                    .ne(RepoRepository::getId, id));
            if (exists != null && exists > 0) {
                throw new BizException(ErrorCodes.ACC_REPO_DUPLICATED, "该项目下已存在相同地址的仓库");
            }
            repo.setRepoUrl(repoUrl);
            repo.setProtocol(repoConnector.protocolOf(repoUrl));
        }
        if (patch.getDefaultBranch() != null) {
            repo.setDefaultBranch(patch.getDefaultBranch().trim());
        }
        if (patch.getBranchPattern() != null) {
            repo.setBranchPattern(patch.getBranchPattern());
        }
        if (patch.getLanguage() != null) {
            repo.setLanguage(patch.getLanguage());
        }
        if (patch.getAutoScan() != null) {
            repo.setAutoScan(patch.getAutoScan());
        }
        if (patch.getStatus() != null) {
            repo.setStatus(patch.getStatus());
        }
        if (patch.getWebhookSecret() != null) {
            repo.setWebhookSecret(patch.getWebhookSecret().isBlank() ? null
                    : AesGcm.encrypt(key(), patch.getWebhookSecret().trim()));
        }
        Long credentialId = saveCredential(repo.getProjectId(), credentialName, credentialType, credential);
        if (credentialId != null) {
            repo.setCredentialId(credentialId);
        }
        repoMapper.updateById(repo);

        RepoCredential credentialRow = repo.getCredentialId() == null ? null
                : credentialMapper.selectById(repo.getCredentialId());
        SysProject project = projectMapper.selectById(repo.getProjectId());
        auditLogWriter.record("ACC", "REPO_UPDATE", "REPO_REPOSITORY", String.valueOf(id), "SUCCESS",
                Map.of("name", repo.getName()));
        return RepoView.of(repo, project == null ? null : project.getName(),
                credentialRow == null ? null : credentialRow.getAuthType(),
                credentialRow == null ? null : credentialRow.getMaskValue());
    }

    /**
     * 删除仓库（逻辑删除）：存在任务或排队/执行中的扫描时拒绝，返回 CS-ACC-2008。
     */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        RepoRepository repo = requireRepo(id);
        projectGuard.check(repo.getProjectId());
        Long tasks = taskMapper.selectCount(new LambdaQueryWrapper<ScanTask>().eq(ScanTask::getRepoId, id));
        if (tasks != null && tasks > 0) {
            throw new BizException(ErrorCodes.ACC_REPO_IN_USE, "仓库已被扫描任务引用，请先删除相关任务");
        }
        Long activeRuns = runMapper.selectCount(new LambdaQueryWrapper<ScanRun>()
                .eq(ScanRun::getRepoId, id)
                .in(ScanRun::getStatus, "QUEUED", "RUNNING"));
        if (activeRuns != null && activeRuns > 0) {
            throw new BizException(ErrorCodes.ACC_REPO_IN_USE, "仓库存在排队或执行中的扫描，暂不能删除");
        }
        repoMapper.deleteById(id);
        auditLogWriter.record("ACC", "REPO_DELETE", "REPO_REPOSITORY", String.valueOf(id), "SUCCESS",
                Map.of("repoUrl", repo.getRepoUrl()));
    }

    /**
     * 测试仓库连通性，支持本地目录与 http(s) Git 地址；不可达抛 CS-ACC-2001。
     */
    public RepoTestView testConnection(String repoUrl, String credentialType, String credential) {
        return RepoTestView.of(repoConnector.test(repoUrl, credentialType, credential));
    }

    /**
     * 同步仓库分支：写 repo_sync_log、repo_branch，并刷新 last_sync_at。
     */
    public SyncResultView sync(Long id) {
        RepoRepository repo = requireRepo(id);
        projectGuard.check(repo.getProjectId());
        long start = System.currentTimeMillis();
        RepoSyncLog syncLog = syncWriter.start(repo, "MANUAL");
        touchCredential(repo.getCredentialId());
        try {
            List<RepoConnector.BranchInfo> branches = repoConnector.listBranches(repo.getRepoUrl(),
                    repo.getDefaultBranch());
            long cost = System.currentTimeMillis() - start;
            SyncResultView result = syncWriter.finishSuccess(repo, syncLog, branches, cost);
            auditLogWriter.record("ACC", "REPO_SYNC", "REPO_REPOSITORY", String.valueOf(id), "SUCCESS",
                    Map.of("branchCount", result.getBranchCount(), "durationMs", result.getDurationMs()));
            log.info("仓库同步成功 repoId={} branchCount={} cost={}ms", id, result.getBranchCount(), cost);
            return result;
        } catch (RuntimeException e) {
            long cost = System.currentTimeMillis() - start;
            syncWriter.finishFailure(repo, syncLog, e.getMessage(), cost);
            auditLogWriter.record("ACC", "REPO_SYNC", "REPO_REPOSITORY", String.valueOf(id), "FAILED",
                    Map.of("error", String.valueOf(e.getMessage())));
            log.warn("仓库同步失败 repoId={} 原因={}", id, e.getMessage());
            throw new BizException(ErrorCodes.ACC_SYNC_FAILED, "仓库同步失败：" + e.getMessage());
        }
    }

    /**
     * 分页查询仓库分支，支持分支名关键字过滤。
     */
    public PageResult<BranchView> branches(Long id, PageQuery query) {
        RepoRepository repo = requireRepo(id);
        projectGuard.check(repo.getProjectId());
        Page<RepoBranch> page = Pages.of(query);
        LambdaQueryWrapper<RepoBranch> wrapper = new LambdaQueryWrapper<RepoBranch>()
                .eq(RepoBranch::getRepoId, id);
        String keyword = query == null ? null : query.getKeyword();
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like(RepoBranch::getBranchName, keyword.trim());
        }
        wrapper.orderByDesc(RepoBranch::getIsDefault).orderByAsc(RepoBranch::getBranchName);
        branchMapper.selectPage(page, wrapper);
        return Pages.toResult(page, BranchView::of);
    }

    /**
     * 校验仓库存在，不存在抛 CS-SYS-1002。
     */
    public RepoRepository requireRepo(Long id) {
        if (id == null) {
            throw BizException.invalid("仓库 ID 不能为空");
        }
        RepoRepository repo = repoMapper.selectById(id);
        if (repo == null) {
            throw new BizException(ErrorCodes.SYS_NOT_FOUND, "仓库不存在");
        }
        return repo;
    }

    /**
     * 解密仓库 Webhook 验签密钥，未配置返回 null。
     */
    public String webhookSecretOf(RepoRepository repo) {
        if (repo == null || repo.getWebhookSecret() == null || repo.getWebhookSecret().isBlank()) {
            return null;
        }
        try {
            return AesGcm.decrypt(key(), repo.getWebhookSecret());
        } catch (RuntimeException e) {
            log.warn("Webhook 密钥解密失败 repoId={} 原因={}", repo.getId(), e.getMessage());
            return null;
        }
    }

    /** 组装状态过滤条件：数字按启用状态，字母按同步状态。 */
    private void applyStatusFilter(LambdaQueryWrapper<RepoRepository> wrapper, String status) {
        if (status == null || status.isBlank()) {
            return;
        }
        String value = status.trim();
        if (value.matches("\\d+")) {
            wrapper.eq(RepoRepository::getStatus, Integer.valueOf(value));
            return;
        }
        String upper = value.toUpperCase();
        if (!SYNC_STATUSES.contains(upper)) {
            throw BizException.invalid("status 仅支持 0/1 或 IDLE/SYNCING/SUCCESS/FAILED");
        }
        wrapper.eq(RepoRepository::getSyncStatus, upper);
    }

    /** 保存加密凭证，未提供凭证时返回 null。 */
    private Long saveCredential(Long projectId, String credentialName, String credentialType, String credential) {
        if (credential == null || credential.isBlank()) {
            return null;
        }
        String authType = credentialType == null || credentialType.isBlank()
                ? "PASSWORD" : credentialType.trim().toUpperCase();
        if (!AUTH_TYPES.contains(authType)) {
            throw new BizException(ErrorCodes.ACC_CREDENTIAL_INVALID, "凭证类型仅支持 PASSWORD/SSH_KEY/TOKEN");
        }
        RepoCredential row = new RepoCredential();
        row.setId(IdGen.nextId());
        row.setProjectId(projectId);
        row.setName(credentialName == null || credentialName.isBlank() ? "仓库凭证" : credentialName.trim());
        row.setAuthType(authType);
        row.setCredentialCipher(AesGcm.encrypt(key(), credential));
        row.setKeyVersion(1);
        row.setMaskValue(AesGcm.mask(credential));
        credentialMapper.insert(row);
        return row.getId();
    }

    /** 记录凭证最近使用时间。 */
    private void touchCredential(Long credentialId) {
        if (credentialId == null) {
            return;
        }
        RepoCredential row = credentialMapper.selectById(credentialId);
        if (row == null) {
            return;
        }
        row.setLastUsedAt(LocalDateTime.now());
        credentialMapper.updateById(row);
    }

    /** 凭证类型规范化，未提供凭证时返回 null。 */
    private String authTypeOf(String credentialType) {
        if (credentialType == null || credentialType.isBlank()) {
            return "PASSWORD";
        }
        return credentialType.trim().toUpperCase();
    }

    /** 批量读取仓库所属项目。 */
    private Map<Long, SysProject> projectsOf(List<RepoRepository> repos) {
        Map<Long, SysProject> projects = new HashMap<>();
        List<Long> ids = new ArrayList<>(repos.stream().map(RepoRepository::getProjectId)
                .filter(java.util.Objects::nonNull).distinct().toList());
        if (ids.isEmpty()) {
            return projects;
        }
        for (SysProject project : projectMapper.selectBatchIds(ids)) {
            projects.put(project.getId(), project);
        }
        return projects;
    }

    /** 批量读取仓库凭证，仅用于取类型与掩码。 */
    private Map<Long, RepoCredential> credentialsOf(List<RepoRepository> repos) {
        Map<Long, RepoCredential> credentials = new HashMap<>();
        List<Long> ids = new ArrayList<>(repos.stream().map(RepoRepository::getCredentialId)
                .filter(java.util.Objects::nonNull).distinct().toList());
        if (ids.isEmpty()) {
            return credentials;
        }
        for (RepoCredential credential : credentialMapper.selectBatchIds(ids)) {
            credentials.put(credential.getId(), credential);
        }
        return credentials;
    }

    /** 派生并缓存 AesGcm 密钥。 */
    private byte[] key() {
        if (credentialKeyCache == null) {
            synchronized (this) {
                if (credentialKeyCache == null) {
                    credentialKeyCache = AesGcm.deriveKey(securityKeys.credentialKey());
                }
            }
        }
        return credentialKeyCache;
    }
}
