package com.codesentry.service.rul;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codesentry.common.api.PageResult;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.security.UserContext;
import com.codesentry.common.util.IdGen;
import com.codesentry.dao.entity.RuleExclusion;
import com.codesentry.dao.mapper.RuleExclusionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 规则级黑白名单服务：按路径、目录、文件或规则维度维护排除（WHITE）与保护（BLACK）条目。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RuleExclusionService {

    /** 白名单。 */
    private static final String TYPE_WHITE = "WHITE";

    /** 黑名单。 */
    private static final String TYPE_BLACK = "BLACK";

    /** 匹配维度。 */
    private static final Set<String> MATCH_TYPES = Set.of("PATH", "DIR", "RULE", "FILE");

    /** 名单最长有效期（天）。 */
    private static final int MAX_EFFECTIVE_DAYS = 180;

    private final RuleExclusionMapper ruleExclusionMapper;

    /** 分页查询名单条目。 */
    public PageResult<RuleExclusion> page(RuleExclusionQuery query) {
        RuleExclusionQuery condition = query == null ? new RuleExclusionQuery() : query;
        LambdaQueryWrapper<RuleExclusion> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(condition.getProjectId() != null, RuleExclusion::getProjectId, condition.getProjectId());
        wrapper.eq(hasText(condition.getRuleId()), RuleExclusion::getRuleId, trimToNull(condition.getRuleId()));
        wrapper.eq(hasText(condition.getExclusionType()), RuleExclusion::getExclusionType,
                upper(condition.getExclusionType()));
        wrapper.eq(hasText(condition.getMatchType()), RuleExclusion::getMatchType,
                upper(condition.getMatchType()));
        wrapper.eq(hasText(condition.getStatus()), RuleExclusion::getStatus, upper(condition.getStatus()));
        String keyword = trimToNull(condition.getKeyword());
        if (keyword != null) {
            wrapper.and(w -> w.like(RuleExclusion::getMatchValue, keyword)
                    .or().like(RuleExclusion::getReason, keyword));
        }
        wrapper.orderByDesc(RuleExclusion::getCreatedAt);
        Page<RuleExclusion> paged = ruleExclusionMapper.selectPage(
                new Page<>(condition.getPage(), condition.getSize()), wrapper);
        return PageResult.of(paged.getTotal(), (int) paged.getCurrent(), (int) paged.getSize(),
                paged.getRecords());
    }

    /** 创建名单条目，默认立即生效并写入审批人为当前用户。 */
    @Transactional(rollbackFor = Exception.class)
    public RuleExclusion create(RuleExclusionCommand command) {
        if (command == null || command.getProjectId() == null) {
            throw BizException.invalid("项目 ID 不能为空");
        }
        String exclusionType = upper(command.getExclusionType());
        if (!TYPE_WHITE.equals(exclusionType) && !TYPE_BLACK.equals(exclusionType)) {
            throw BizException.invalid("名单类型仅支持 WHITE / BLACK");
        }
        String matchType = upper(command.getMatchType());
        if (matchType == null || !MATCH_TYPES.contains(matchType)) {
            throw BizException.invalid("匹配维度仅支持 PATH / DIR / RULE / FILE");
        }
        String matchValue = trimToNull(command.getMatchValue());
        if (matchValue == null) {
            throw BizException.invalid("匹配值不能为空");
        }
        if (matchValue.length() > 512) {
            throw BizException.invalid("匹配值不能超过 512 个字符");
        }
        String reason = trimToNull(command.getReason());
        if (reason == null) {
            throw BizException.of(ErrorCodes.ISS_REASON_REQUIRED, "名单理由不能为空");
        }
        if (reason.length() > 512) {
            throw BizException.invalid("名单理由不能超过 512 个字符");
        }
        String ruleId = trimToNull(command.getRuleId());
        if ("RULE".equals(matchType) && ruleId == null) {
            throw BizException.invalid("按规则排除时必须指定规则 ID");
        }
        int days = command.getEffectiveDays() == null ? 90 : command.getEffectiveDays();
        if (days < 1 || days > MAX_EFFECTIVE_DAYS) {
            throw BizException.invalid("生效天数必须在 1 到 " + MAX_EFFECTIVE_DAYS + " 之间");
        }
        LambdaQueryWrapper<RuleExclusion> duplicate = new LambdaQueryWrapper<RuleExclusion>()
                .eq(RuleExclusion::getProjectId, command.getProjectId())
                .eq(RuleExclusion::getExclusionType, exclusionType)
                .eq(RuleExclusion::getMatchType, matchType)
                .eq(RuleExclusion::getMatchValue, matchValue)
                .ne(RuleExclusion::getStatus, "REVOKED");
        if (ruleId != null) {
            duplicate.eq(RuleExclusion::getRuleId, ruleId);
        } else {
            duplicate.isNull(RuleExclusion::getRuleId);
        }
        Long exists = ruleExclusionMapper.selectCount(duplicate);
        if (exists != null && exists > 0) {
            throw BizException.of(ErrorCodes.ISS_EXCLUSION_DUPLICATED, "同名名单条目已存在");
        }

        LocalDateTime now = LocalDateTime.now();
        RuleExclusion exclusion = new RuleExclusion();
        exclusion.setId(IdGen.nextId());
        exclusion.setProjectId(command.getProjectId());
        exclusion.setRepoId(command.getRepoId());
        exclusion.setExclusionType(exclusionType);
        exclusion.setMatchType(matchType);
        exclusion.setMatchValue(matchValue);
        exclusion.setRuleId(ruleId);
        exclusion.setReason(reason);
        exclusion.setEffectiveFrom(now);
        exclusion.setEffectiveTo(now.plusDays(days));
        exclusion.setStatus("ACTIVE");
        exclusion.setApproverId(operator());
        ruleExclusionMapper.insert(exclusion);
        log.info("项目 {} 新增 {} 名单条目 {}", command.getProjectId(), exclusionType, matchValue);
        return exclusion;
    }

    /** 撤销名单条目，置为 REVOKED 并逻辑删除。 */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        if (id == null) {
            throw BizException.invalid("名单 ID 不能为空");
        }
        RuleExclusion exclusion = ruleExclusionMapper.selectById(id);
        if (exclusion == null) {
            throw BizException.notFound("名单条目");
        }
        exclusion.setStatus("REVOKED");
        ruleExclusionMapper.updateById(exclusion);
        ruleExclusionMapper.deleteById(id);
    }

    /** 查询项目内生效的名单条目，供报表与看板复用。 */
    public List<RuleExclusion> activeOf(Long projectId) {
        return ruleExclusionMapper.selectList(new LambdaQueryWrapper<RuleExclusion>()
                .eq(projectId != null, RuleExclusion::getProjectId, projectId)
                .eq(RuleExclusion::getStatus, "ACTIVE")
                .orderByDesc(RuleExclusion::getCreatedAt));
    }

    /** 当前操作人。 */
    private Long operator() {
        Long userId = UserContext.currentUserId();
        return userId == null ? 0L : userId;
    }

    /** 大写归一化。 */
    private String upper(String value) {
        String text = trimToNull(value);
        return text == null ? null : text.toUpperCase(Locale.ROOT);
    }

    /** 空白判断。 */
    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    /** 空白字符串转 null。 */
    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String text = value.trim();
        return text.isEmpty() ? null : text;
    }
}
