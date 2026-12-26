package com.codesentry.service.rul;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codesentry.common.api.PageResult;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.util.IdGen;
import com.codesentry.dao.entity.RuleDefinition;
import com.codesentry.dao.entity.RuleExclusion;
import com.codesentry.dao.entity.RuleSet;
import com.codesentry.dao.entity.RuleSetItem;
import com.codesentry.dao.entity.SysProject;
import com.codesentry.dao.mapper.RuleDefinitionMapper;
import com.codesentry.dao.mapper.RuleExclusionMapper;
import com.codesentry.dao.mapper.RuleSetItemMapper;
import com.codesentry.dao.mapper.RuleSetMapper;
import com.codesentry.dao.mapper.SysProjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 规则集服务：规则集查询、项目绑定与项目生效规则集查询。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RuleSetService {

    private final RuleSetMapper ruleSetMapper;
    private final RuleSetItemMapper ruleSetItemMapper;
    private final RuleDefinitionMapper ruleDefinitionMapper;
    private final SysProjectMapper sysProjectMapper;

    /** 分页查询规则集。 */
    public PageResult<RuleSetView> page(String keyword, int page, int size) {
        LambdaQueryWrapper<RuleSet> wrapper = new LambdaQueryWrapper<>();
        String text = keyword == null ? null : keyword.trim();
        if (text != null && !text.isEmpty()) {
            wrapper.and(w -> w.like(RuleSet::getName, text).or().like(RuleSet::getCode, text));
        }
        wrapper.orderByDesc(RuleSet::getIsDefault).orderByDesc(RuleSet::getCreatedAt);
        Page<RuleSet> paged = ruleSetMapper.selectPage(new Page<>(Math.max(page, 1), clampSize(size)), wrapper);
        List<RuleSetView> views = new ArrayList<>();
        for (RuleSet ruleSet : paged.getRecords()) {
            views.add(toView(ruleSet));
        }
        return PageResult.of(paged.getTotal(), (int) paged.getCurrent(), (int) paged.getSize(), views);
    }

    /** 查询规则集详情。 */
    public RuleSetView detail(Long ruleSetId) {
        RuleSet ruleSet = ruleSetMapper.selectById(ruleSetId);
        if (ruleSet == null) {
            throw BizException.of(ErrorCodes.RUL_NOT_FOUND, "规则集不存在：" + ruleSetId);
        }
        return toView(ruleSet);
    }

    /** 绑定规则集到项目，写入 sys_project.rule_set_id。 */
    @Transactional(rollbackFor = Exception.class)
    public RuleSetView bind(Long ruleSetId, Long projectId) {
        if (projectId == null) {
            throw BizException.invalid("项目 ID 不能为空");
        }
        SysProject project = sysProjectMapper.selectById(projectId);
        if (project == null) {
            throw BizException.notFound("项目");
        }
        RuleSet ruleSet = ruleSetMapper.selectById(ruleSetId);
        if (ruleSet == null) {
            throw BizException.of(ErrorCodes.RUL_NOT_FOUND, "规则集不存在：" + ruleSetId);
        }
        if (ruleSet.getStatus() != null && ruleSet.getStatus() == 0) {
            throw BizException.of(ErrorCodes.RUL_SET_LOCKED, "规则集已停用，不能绑定：" + ruleSet.getCode());
        }
        project.setRuleSetId(ruleSetId);
        sysProjectMapper.updateById(project);
        log.info("项目 {} 绑定规则集 {}", projectId, ruleSetId);
        return toView(ruleSet);
    }

    /** 查询项目生效规则集：项目绑定优先，其次全局默认规则集。 */
    public RuleSetView projectRuleSet(Long projectId) {
        if (projectId == null) {
            throw BizException.invalid("项目 ID 不能为空");
        }
        SysProject project = sysProjectMapper.selectById(projectId);
        if (project == null) {
            throw BizException.notFound("项目");
        }
        RuleSet ruleSet = null;
        if (project.getRuleSetId() != null) {
            ruleSet = ruleSetMapper.selectById(project.getRuleSetId());
        }
        if (ruleSet == null) {
            List<RuleSet> defaults = ruleSetMapper.selectList(new LambdaQueryWrapper<RuleSet>()
                    .eq(RuleSet::getIsDefault, 1)
                    .eq(RuleSet::getStatus, 1)
                    .orderByDesc(RuleSet::getCreatedAt));
            ruleSet = defaults.isEmpty() ? null : defaults.get(0);
        }
        if (ruleSet == null) {
            throw BizException.of(ErrorCodes.RUL_NOT_FOUND, "项目未绑定规则集，且不存在全局默认规则集");
        }
        return toView(ruleSet);
    }

    /** 规则集转视图，补充启停项与规则明细。 */
    private RuleSetView toView(RuleSet ruleSet) {
        List<RuleSetItem> items = ruleSetItemMapper.selectList(new LambdaQueryWrapper<RuleSetItem>()
                .eq(RuleSetItem::getRuleSetId, ruleSet.getId())
                .orderByAsc(RuleSetItem::getSortNo));
        Set<String> ruleIds = new LinkedHashSet<>();
        for (RuleSetItem item : items) {
            if (item.getRuleId() != null) {
                ruleIds.add(item.getRuleId());
            }
        }
        List<RuleDefinition> rules = ruleIds.isEmpty()
                ? List.of()
                : ruleDefinitionMapper.selectList(new LambdaQueryWrapper<RuleDefinition>()
                        .in(RuleDefinition::getRuleId, ruleIds)
                        .orderByAsc(RuleDefinition::getRuleId));
        RuleSetView view = new RuleSetView();
        view.setRuleSet(ruleSet);
        view.setItems(items);
        view.setRules(rules);
        return view;
    }

    /** 每页条数兜底。 */
    private int clampSize(int size) {
        if (size < 1) {
            return 20;
        }
        return Math.min(size, 200);
    }
}
