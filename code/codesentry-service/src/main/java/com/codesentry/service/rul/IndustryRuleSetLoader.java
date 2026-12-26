package com.codesentry.service.rul;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.codesentry.common.util.IdGen;
import com.codesentry.common.util.JsonUtil;
import com.codesentry.dao.entity.RuleDefinition;
import com.codesentry.dao.entity.RuleSet;
import com.codesentry.dao.entity.RuleSetItem;
import com.codesentry.dao.mapper.RuleDefinitionMapper;
import com.codesentry.dao.mapper.RuleSetItemMapper;
import com.codesentry.dao.mapper.RuleSetMapper;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 行业预置规则集加载器：按行业/合规框架生成规则集并自动绑定匹配的规则。
 *
 * <p>预置 6 套：金融（等保三级+监管）、政务（等保合规）、互联网（OWASP Top 10）、
 * 制造/工控、代码质量基线、CWE Top 25 专项。规则集用"筛选条件"描述（类别/等级/CWE），
 * 加载时按条件从规则库选出规则并绑定，规则后续新增时再次启动会自动补入。</p>
 *
 * <p>幂等：规则集按 code 判重，已绑定规则按 (ruleSetId, ruleId) 判重。</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class IndustryRuleSetLoader implements ApplicationRunner {

    private static final String PRESET_PATH = "rules/industry-rule-sets.json";

    private final RuleSetMapper ruleSetMapper;
    private final RuleSetItemMapper ruleSetItemMapper;
    private final RuleDefinitionMapper ruleDefinitionMapper;

    /** 是否启用行业规则集预置，默认开启。 */
    @Value("${codesentry.engine.seed-industry-sets:true}")
    private boolean enabled;

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            return;
        }
        try {
            int[] result = load();
            if (result[0] > 0 || result[1] > 0) {
                log.info("行业规则集加载完成：新建规则集 {} 套，绑定规则 {} 条", result[0], result[1]);
            }
        } catch (RuntimeException e) {
            log.warn("行业规则集加载失败（不影响启动）：{}", e.getMessage());
        }
    }

    /** 执行加载，返回 [新建规则集数, 新增绑定数]。 */
    public int[] load() {
        JsonNode root = readPresets();
        if (root == null) {
            return new int[]{0, 0};
        }
        int created = 0;
        int bound = 0;
        for (JsonNode preset : root.path("ruleSets")) {
            String code = preset.path("code").asText("");
            if (code.isBlank()) {
                continue;
            }
            RuleSet set = ensureRuleSet(code, preset);
            if (set.getVersion() == null || set.getVersion() == 0) {
                created++;
            }
            bound += bindRules(set.getId(), preset.path("filter"));
        }
        return new int[]{created, bound};
    }

    private JsonNode readPresets() {
        try (InputStream in = new ClassPathResource(PRESET_PATH).getInputStream()) {
            return JsonUtil.mapper().readTree(in);
        } catch (Exception e) {
            log.debug("未找到行业规则集定义 {}：{}", PRESET_PATH, e.getMessage());
            return null;
        }
    }

    /** 规则集主记录：按 code 判重，已存在则补齐名称与说明。 */
    private RuleSet ensureRuleSet(String code, JsonNode preset) {
        RuleSet existing = ruleSetMapper.selectOne(new LambdaQueryWrapper<RuleSet>()
                .eq(RuleSet::getCode, code).last("limit 1"));
        String name = preset.path("name").asText(code);
        String scope = preset.path("scope").asText("SYSTEM");
        String description = preset.path("description").asText("");
        if (existing != null) {
            boolean changed = false;
            if (!name.equals(existing.getName())) {
                existing.setName(name);
                changed = true;
            }
            if (changed) {
                ruleSetMapper.updateById(existing);
            }
            return existing;
        }
        RuleSet set = new RuleSet();
        set.setId(IdGen.nextId());
        set.setCode(code);
        set.setName(name);
        set.setScope(scope);
        set.setIsDefault(0);
        set.setVersion(1);
        set.setStatus(1);
        ruleSetMapper.insert(set);
        log.info("新建行业规则集 {}（{}）：{}", code, name, description);
        return set;
    }

    /** 按筛选条件绑定规则，返回新增绑定数。 */
    private int bindRules(Long ruleSetId, JsonNode filter) {
        List<RuleDefinition> candidates = ruleDefinitionMapper.selectList(
                new LambdaQueryWrapper<RuleDefinition>().eq(RuleDefinition::getStatus, 1));
        Set<String> categories = readArray(filter.path("categories"));
        Set<String> severities = readArray(filter.path("severities"));
        Set<String> cweIds = readArray(filter.path("cweIds"));
        Set<String> languages = readArray(filter.path("languages"));

        List<RuleDefinition> matched = new ArrayList<>();
        for (RuleDefinition rule : candidates) {
            if (!categories.isEmpty() && !categoryMatches(categories, rule.getCategory())) {
                continue;
            }
            if (!severities.isEmpty()
                    && !severities.contains(upper(rule.getSeverity()))) {
                continue;
            }
            if (!cweIds.isEmpty()) {
                String cwe = upper(rule.getCweId());
                if (cwe == null || !cweIds.contains(cwe)) {
                    continue;
                }
            }
            if (!languages.isEmpty() && !languages.contains(upper(rule.getLanguage()))
                    && !"OTHER".equalsIgnoreCase(rule.getLanguage())) {
                continue;
            }
            matched.add(rule);
        }

        Set<String> alreadyBound = new HashSet<>();
        for (RuleSetItem item : ruleSetItemMapper.selectList(new LambdaQueryWrapper<RuleSetItem>()
                .eq(RuleSetItem::getRuleSetId, ruleSetId))) {
            alreadyBound.add(item.getRuleId());
        }
        int added = 0;
        int sort = alreadyBound.size();
        for (RuleDefinition rule : matched) {
            if (alreadyBound.contains(rule.getRuleId())) {
                continue;
            }
            RuleSetItem item = new RuleSetItem();
            item.setId(IdGen.nextId());
            item.setRuleSetId(ruleSetId);
            item.setRuleId(rule.getRuleId());
            item.setEnabled(1);
            item.setSortNo(++sort);
            ruleSetItemMapper.insert(item);
            added++;
        }
        return added;
    }

    /** 规则可能带多个维度（逗号分隔），任一命中筛选集即算匹配。 */
    private static boolean categoryMatches(Set<String> wanted, String actual) {
        if (actual == null) {
            return false;
        }
        for (String part : actual.split(",")) {
            if (wanted.contains(upper(part.trim()))) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> readArray(JsonNode node) {
        Set<String> values = new HashSet<>();
        if (node != null && node.isArray()) {
            for (JsonNode item : node) {
                values.add(upper(item.asText("")));
            }
        }
        return values;
    }

    private static String upper(String text) {
        return text == null ? null : text.toUpperCase(Locale.ROOT);
    }
}
