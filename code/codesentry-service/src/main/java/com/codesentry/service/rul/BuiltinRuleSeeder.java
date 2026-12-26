package com.codesentry.service.rul;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.codesentry.common.util.IdGen;
import com.codesentry.dao.entity.RuleDefinition;
import com.codesentry.dao.entity.RuleSet;
import com.codesentry.dao.entity.RuleSetItem;
import com.codesentry.dao.mapper.RuleDefinitionMapper;
import com.codesentry.dao.mapper.RuleSetItemMapper;
import com.codesentry.dao.mapper.RuleSetMapper;
import com.codesentry.engine.RuleSpec;
import com.codesentry.engine.builtin.BuiltinRuleCatalog;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 内置规则初始化器：启动时补齐内置规则目录中尚未落库的规则，并把内置规则补入默认规则集。
 * <p>库中已存在的同名 rule_id 不会被覆盖，便于用户在界面调整内置规则；初始化失败仅告警不阻断启动。</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class BuiltinRuleSeeder implements ApplicationRunner {

    private final RuleDefinitionMapper ruleDefinitionMapper;
    private final RuleSetMapper ruleSetMapper;
    private final RuleSetItemMapper ruleSetItemMapper;

    /** 是否启用内置规则补种，默认开启。 */
    @Value("${codesentry.engine.seed-builtin-rules:true}")
    private boolean enabled;

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            return;
        }
        try {
            int inserted = seedRules();
            int bound = seedDefaultRuleSet();
            if (inserted > 0 || bound > 0) {
                log.info("内置规则初始化完成：补齐规则 {} 条，补入默认规则集 {} 条", inserted, bound);
            }
        } catch (RuntimeException e) {
            log.warn("内置规则初始化失败（不影响启动）：{}", e.getMessage());
        }
    }

    /** 补齐缺失的内置规则，返回新增条数。 */
    private int seedRules() {
        int inserted = 0;
        for (RuleSpec spec : BuiltinRuleCatalog.defaults()) {
            Long exists = ruleDefinitionMapper.selectCount(new LambdaQueryWrapper<RuleDefinition>()
                    .eq(RuleDefinition::getRuleId, spec.getRuleId()));
            if (exists != null && exists > 0) {
                continue;
            }
            RuleDefinition definition = new RuleDefinition();
            definition.setId(IdGen.nextId());
            definition.setRuleId(spec.getRuleId());
            definition.setName(spec.getName());
            definition.setEngineCode(spec.getEngineCode());
            definition.setLanguage(spec.getLanguage());
            definition.setCategory(spec.getCategory());
            definition.setSeverity(spec.getSeverity());
            definition.setCweId(spec.getCweId() == null || spec.getCweId().isBlank() ? null : spec.getCweId());
            definition.setDescription(spec.getDescription());
            definition.setRemediation(spec.getRemediation());
            definition.setPatternJson(spec.getPatternJson());
            definition.setBuiltin(1);
            definition.setStatus(1);
            definition.setVersion(1);
            ruleDefinitionMapper.insert(definition);
            inserted++;
        }
        return inserted;
    }

    /** 把内置规则补入默认规则集，保证新增内置规则默认生效。 */
    private int seedDefaultRuleSet() {
        List<RuleSet> defaults = ruleSetMapper.selectList(new LambdaQueryWrapper<RuleSet>()
                .eq(RuleSet::getIsDefault, 1)
                .eq(RuleSet::getStatus, 1));
        if (defaults.isEmpty()) {
            return 0;
        }
        RuleSet ruleSet = defaults.get(0);
        List<RuleSetItem> items = ruleSetItemMapper.selectList(new LambdaQueryWrapper<RuleSetItem>()
                .eq(RuleSetItem::getRuleSetId, ruleSet.getId()));
        int maxSort = items.stream()
                .map(RuleSetItem::getSortNo)
                .filter(value -> value != null)
                .max(Integer::compareTo)
                .orElse(0);
        int bound = 0;
        for (RuleSpec spec : BuiltinRuleCatalog.defaults()) {
            boolean exists = items.stream().anyMatch(item -> spec.getRuleId().equals(item.getRuleId()));
            if (exists) {
                continue;
            }
            RuleSetItem item = new RuleSetItem();
            item.setId(IdGen.nextId());
            item.setRuleSetId(ruleSet.getId());
            item.setRuleId(spec.getRuleId());
            item.setEnabled(1);
            item.setSortNo(++maxSort);
            ruleSetItemMapper.insert(item);
            bound++;
        }
        return bound;
    }
}
