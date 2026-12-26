package com.codesentry.service.res;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codesentry.common.api.PageQuery;
import com.codesentry.common.api.PageResult;
import com.codesentry.common.enums.Enums;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.security.UserContext;
import com.codesentry.common.util.IdGen;
import com.codesentry.dao.entity.ResExclusion;
import com.codesentry.dao.mapper.ResExclusionMapper;
import com.codesentry.service.aud.AuditService;
import com.codesentry.service.contract.ContractTypes;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 结果级黑白名单服务：实现跨域契约 {@link ContractTypes.ExclusionMatcher}，
 * 提供分页/创建/审批/撤销与到期自动失效，并在本地缓存（ConcurrentHashMap + 过期时间）中维护每项目生效名单。
 * 匹配顺序固定为 BLACK（保护）优先于 WHITE（抑制）。
 */
@Slf4j
@Service
public class ExclusionService implements ContractTypes.ExclusionMatcher {

    /** 名单有效期最长天数。 */
    private static final int MAX_VALID_DAYS = 365;
    /** 申请理由最少字符数。 */
    private static final int MIN_REASON_LENGTH = 10;
    /** 到期任务单次处理上限，避免一次事务过大。 */
    private static final int EXPIRE_BATCH = 2000;

    private final ResExclusionMapper mapper;
    private final AuditService auditService;
    private final long cacheTtlMillis;
    private final Map<Long, CacheEntry> cache = new ConcurrentHashMap<>();

    public ExclusionService(ResExclusionMapper mapper, AuditService auditService,
                            @Value("${codesentry.exclusion.cache-ttl-seconds:300}") long cacheTtlSeconds) {
        this.mapper = mapper;
        this.auditService = auditService;
        this.cacheTtlMillis = Math.max(1, cacheTtlSeconds) * 1000L;
    }

    @Override
    public ContractTypes.ExclusionVerdict match(Long projectId, Long issueId, String fingerprint, String filePath,
                                                String ruleId) {
        if (projectId == null) {
            return ContractTypes.ExclusionVerdict.NONE;
        }
        boolean whiteMatched = false;
        for (ResExclusion exclusion : activeExclusions(projectId)) {
            if (!matches(exclusion, issueId, fingerprint, filePath, ruleId)) {
                continue;
            }
            if (Enums.ExclusionType.BLACK.name().equalsIgnoreCase(exclusion.getExclusionType())) {
                return ContractTypes.ExclusionVerdict.BLACK;
            }
            whiteMatched = true;
        }
        return whiteMatched ? ContractTypes.ExclusionVerdict.WHITE : ContractTypes.ExclusionVerdict.NONE;
    }

    @Override
    public long countByProject(Long projectId, Enums.ExclusionType type) {
        if (projectId == null || type == null) {
            return 0L;
        }
        return activeExclusions(projectId).stream()
                .filter(exclusion -> type.name().equalsIgnoreCase(exclusion.getExclusionType()))
                .count();
    }

    /** 分页查询名单：按类型、状态、项目过滤，编号/目标值支持关键字。 */
    public PageResult<ResExclusion> list(PageQuery query, String exclusionType, String status, Long projectId) {
        Page<ResExclusion> page = new Page<>(query.getPage(), query.getSize());
        Page<ResExclusion> result = mapper.selectPage(page, Wrappers.lambdaQuery(ResExclusion.class)
                .eq(StringUtils.hasText(exclusionType), ResExclusion::getExclusionType, upper(exclusionType))
                .eq(StringUtils.hasText(status), ResExclusion::getStatus, upper(status))
                .eq(projectId != null, ResExclusion::getProjectId, projectId)
                .and(StringUtils.hasText(query.getKeyword()), w -> w.like(ResExclusion::getTargetRef,
                        query.getKeyword()).or().like(ResExclusion::getReason, query.getKeyword()))
                .orderByDesc(ResExclusion::getCreatedAt).orderByDesc(ResExclusion::getId));
        return PageResult.of(result.getTotal(), query.getPage(), query.getSize(), result.getRecords());
    }

    /** 创建名单：BLACK 直接 ACTIVE，WHITE 建为 PENDING 待审批；重复目标返回 CS-ISS-5016。 */
    @Transactional(rollbackFor = Exception.class)
    public ResExclusion create(ExclusionCommand command) {
        Enums.ExclusionType type = parseType(command.exclusionType());
        Enums.ExclusionScope scope = parseScope(command.scope());
        String targetRef = requireTarget(scope, command.targetRef());
        String reason = validateReason(command.reason());
        LocalDateTime validFrom = command.validFrom() == null ? LocalDateTime.now() : command.validFrom();
        LocalDateTime validTo = requireValidTo(validFrom, command.validTo());
        if (command.projectId() == null) {
            throw BizException.invalid("名单必须归属项目");
        }
        Long duplicated = mapper.selectCount(Wrappers.lambdaQuery(ResExclusion.class)
                .eq(ResExclusion::getProjectId, command.projectId())
                .eq(ResExclusion::getExclusionType, type.name())
                .eq(ResExclusion::getScope, scope.name())
                .eq(ResExclusion::getTargetRef, targetRef)
                .in(ResExclusion::getStatus, Enums.ExclusionStatus.PENDING.name(),
                        Enums.ExclusionStatus.ACTIVE.name()));
        if (duplicated != null && duplicated > 0) {
            throw new BizException(ErrorCodes.ISS_EXCLUSION_DUPLICATED, "该目标已存在生效或待审批的同类名单");
        }
        ResExclusion exclusion = new ResExclusion();
        exclusion.setId(IdGen.nextId());
        exclusion.setProjectId(command.projectId());
        exclusion.setExclusionType(type.name());
        exclusion.setScope(scope.name());
        exclusion.setTargetRef(targetRef);
        exclusion.setRuleId(scope == Enums.ExclusionScope.RULE ? targetRef : null);
        exclusion.setFilePath(scope == Enums.ExclusionScope.FILE ? targetRef : null);
        exclusion.setReason(reason);
        exclusion.setValidFrom(validFrom);
        exclusion.setValidTo(validTo);
        exclusion.setStatus(type == Enums.ExclusionType.BLACK
                ? Enums.ExclusionStatus.ACTIVE.name() : Enums.ExclusionStatus.PENDING.name());
        exclusion.setApplyBy(UserContext.currentUserId());
        exclusion.setApproveBy(type == Enums.ExclusionType.BLACK ? UserContext.currentUserId() : null);
        exclusion.setApproveAt(type == Enums.ExclusionType.BLACK ? LocalDateTime.now() : null);
        exclusion.setHitCount(0L);
        mapper.insert(exclusion);
        auditService.record(command.projectId(), null, issueIdOf(scope, targetRef), Enums.AuditAction.EXCLUSION_APPLY,
                "新建" + typeLabel(type) + "：" + reason, null, exclusion);
        evict(command.projectId());
        return exclusion;
    }

    /** 审批通过：仅 PENDING 可审批，通过后立即进入生效集合。 */
    @Transactional(rollbackFor = Exception.class)
    public ResExclusion approve(Long id) {
        ResExclusion exclusion = require(id);
        if (!Enums.ExclusionStatus.PENDING.name().equals(exclusion.getStatus())) {
            throw BizException.invalid("仅待审批名单可以审批，当前状态：" + exclusion.getStatus());
        }
        ResExclusion before = copyOf(exclusion);
        exclusion.setStatus(Enums.ExclusionStatus.ACTIVE.name());
        exclusion.setApproveBy(UserContext.currentUserId());
        exclusion.setApproveAt(LocalDateTime.now());
        mapper.updateById(exclusion);
        auditService.record(exclusion.getProjectId(), null, issueIdOf(exclusion), Enums.AuditAction.EXCLUSION_APPLY,
                "名单审批通过：" + exclusion.getReason(), before, exclusion);
        evict(exclusion.getProjectId());
        return exclusion;
    }

    /** 撤销名单：ACTIVE/PENDING 可撤销，撤销后不再参与匹配。 */
    @Transactional(rollbackFor = Exception.class)
    public ResExclusion revoke(Long id) {
        ResExclusion exclusion = require(id);
        if (Enums.ExclusionStatus.REVOKED.name().equals(exclusion.getStatus())
                || Enums.ExclusionStatus.EXPIRED.name().equals(exclusion.getStatus())) {
            throw BizException.invalid("名单已失效，无需撤销：" + exclusion.getStatus());
        }
        ResExclusion before = copyOf(exclusion);
        exclusion.setStatus(Enums.ExclusionStatus.REVOKED.name());
        mapper.updateById(exclusion);
        auditService.record(exclusion.getProjectId(), null, issueIdOf(exclusion), Enums.AuditAction.EXCLUSION_REVOKE,
                "名单手动撤销（REVOKED）", before, exclusion);
        evict(exclusion.getProjectId());
        return exclusion;
    }

    /** 每日 00:20 到期任务：ACTIVE 且 valid_to 已过的名单置为 EXPIRED 并写审计。 */
    @Scheduled(cron = "0 20 0 * * ?")
    @Transactional(rollbackFor = Exception.class)
    public void expireOverdue() {
        LocalDateTime now = LocalDateTime.now();
        List<ResExclusion> overdue = mapper.selectList(Wrappers.lambdaQuery(ResExclusion.class)
                .eq(ResExclusion::getStatus, Enums.ExclusionStatus.ACTIVE.name())
                .lt(ResExclusion::getValidTo, now)
                .last("LIMIT " + EXPIRE_BATCH));
        int expired = 0;
        for (ResExclusion exclusion : overdue) {
            ResExclusion before = copyOf(exclusion);
            exclusion.setStatus(Enums.ExclusionStatus.EXPIRED.name());
            mapper.updateById(exclusion);
            auditService.record(exclusion.getProjectId(), null, issueIdOf(exclusion),
                    Enums.AuditAction.EXCLUSION_REVOKE, "名单到期自动失效（EXPIRED）", before, exclusion);
            evict(exclusion.getProjectId());
            expired++;
        }
        if (expired > 0) {
            log.info("黑名单到期任务完成，自动失效 {} 条", expired);
        } else {
            log.debug("黑名单到期任务完成，无到期名单");
        }
        if (!overdue.isEmpty()) {
            cache.clear();
        }
    }

    /** 项目当前生效名单（ACTIVE 且在有效期内），5 分钟本地缓存。 */
    private List<ResExclusion> activeExclusions(Long projectId) {
        long now = System.currentTimeMillis();
        CacheEntry entry = cache.get(projectId);
        if (entry != null && entry.expireAt() > now) {
            return entry.items();
        }
        LocalDateTime at = LocalDateTime.now();
        List<ResExclusion> items = mapper.selectList(Wrappers.lambdaQuery(ResExclusion.class)
                .eq(ResExclusion::getProjectId, projectId)
                .eq(ResExclusion::getStatus, Enums.ExclusionStatus.ACTIVE.name())
                .le(ResExclusion::getValidFrom, at)
                .ge(ResExclusion::getValidTo, at));
        List<ResExclusion> snapshot = List.copyOf(items);
        cache.put(projectId, new CacheEntry(snapshot, now + cacheTtlMillis));
        return snapshot;
    }

    /** 单条名单与结果的匹配：ISSUE 按问题 ID、FINGERPRINT 全等、FILE 路径前缀、RULE 规则 ID 全等。 */
    private boolean matches(ResExclusion exclusion, Long issueId, String fingerprint, String filePath, String ruleId) {
        String target = exclusion.getTargetRef();
        if (target == null || target.isBlank()) {
            return false;
        }
        Enums.ExclusionScope scope = scopeOrNull(exclusion.getScope());
        if (scope == null) {
            return false;
        }
        return switch (scope) {
            case ISSUE -> issueId != null && target.equals(String.valueOf(issueId));
            case FINGERPRINT -> fingerprint != null && target.equalsIgnoreCase(fingerprint);
            case FILE -> filePath != null && !filePath.isBlank() && filePath.replace('\\', '/').startsWith(target);
            case RULE -> ruleId != null && target.equalsIgnoreCase(ruleId);
            // add by ydlixd 20261210 原问题：switch 未声明 default，新增名单维度时缺少统一兜底；现改为：补 default 返回 false（不匹配），与原"无命中即不排除"的语义完全等价
            default -> false;
        };
    }

    private ResExclusion require(Long id) {
        ResExclusion exclusion = id == null ? null : mapper.selectById(id);
        if (exclusion == null) {
            throw BizException.notFound("名单记录");
        }
        return exclusion;
    }

    private Enums.ExclusionType parseType(String value) {
        if (StringUtils.hasText(value)) {
            for (Enums.ExclusionType type : Enums.ExclusionType.values()) {
                if (type.name().equalsIgnoreCase(value)) {
                    return type;
                }
            }
        }
        throw BizException.invalid("名单类型仅支持 WHITE 或 BLACK");
    }

    private Enums.ExclusionScope parseScope(String value) {
        Enums.ExclusionScope scope = scopeOrNull(value);
        if (scope == null) {
            throw BizException.invalid("匹配范围仅支持 ISSUE/FINGERPRINT/FILE/RULE");
        }
        return scope;
    }

    /** 宽松解析范围：非法值返回 null，用于匹配阶段忽略脏数据而不是抛错。 */
    private Enums.ExclusionScope scopeOrNull(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        for (Enums.ExclusionScope scope : Enums.ExclusionScope.values()) {
            if (scope.name().equalsIgnoreCase(value)) {
                return scope;
            }
        }
        return null;
    }

    private String requireTarget(Enums.ExclusionScope scope, String targetRef) {
        if (!StringUtils.hasText(targetRef)) {
            throw BizException.invalid("目标值不能为空");
        }
        String target = targetRef.trim();
        if (scope == Enums.ExclusionScope.ISSUE) {
            try {
                Long.parseLong(target);
            } catch (NumberFormatException e) {
                throw BizException.invalid("ISSUE 范围的目标值必须是问题 ID");
            }
        }
        if (target.length() > 512) {
            throw BizException.invalid("目标值长度不能超过 512");
        }
        return scope == Enums.ExclusionScope.FILE ? target.replace('\\', '/') : target;
    }

    private String validateReason(String reason) {
        if (!StringUtils.hasText(reason) || reason.trim().length() < MIN_REASON_LENGTH) {
            throw BizException.invalid("申请理由必填且不少于 " + MIN_REASON_LENGTH + " 个字符");
        }
        String trimmed = reason.trim();
        return trimmed.length() > 512 ? trimmed.substring(0, 512) : trimmed;
    }

    private LocalDateTime requireValidTo(LocalDateTime validFrom, LocalDateTime validTo) {
        if (validTo == null) {
            throw BizException.invalid("生效止时间不能为空");
        }
        if (!validTo.isAfter(validFrom)) {
            throw BizException.invalid("生效止时间必须晚于生效起时间");
        }
        if (Duration.between(validFrom, validTo).toDays() > MAX_VALID_DAYS) {
            throw BizException.invalid("名单有效期不能超过 " + MAX_VALID_DAYS + " 天");
        }
        return validTo;
    }

    private Long issueIdOf(ResExclusion exclusion) {
        Enums.ExclusionScope scope = scopeOrNull(exclusion.getScope());
        return scope == null ? 0L : issueIdOf(scope, exclusion.getTargetRef());
    }

    private Long issueIdOf(Enums.ExclusionScope scope, String targetRef) {
        if (scope != Enums.ExclusionScope.ISSUE) {
            return 0L;
        }
        try {
            return Long.parseLong(targetRef);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private ResExclusion copyOf(ResExclusion source) {
        ResExclusion copy = new ResExclusion();
        copy.setId(source.getId());
        copy.setProjectId(source.getProjectId());
        copy.setExclusionType(source.getExclusionType());
        copy.setScope(source.getScope());
        copy.setTargetRef(source.getTargetRef());
        copy.setReason(source.getReason());
        copy.setValidFrom(source.getValidFrom());
        copy.setValidTo(source.getValidTo());
        copy.setStatus(source.getStatus());
        return copy;
    }

    private void evict(Long projectId) {
        if (projectId != null) {
            cache.remove(projectId);
        }
    }

    private String typeLabel(Enums.ExclusionType type) {
        return type == Enums.ExclusionType.BLACK ? "黑名单（保护）" : "白名单（抑制）";
    }

    private static String upper(String value) {
        return value == null ? null : value.toUpperCase(Locale.ROOT);
    }

    /** 单个项目的生效名单缓存项。 */
    private record CacheEntry(List<ResExclusion> items, long expireAt) {
    }
}
