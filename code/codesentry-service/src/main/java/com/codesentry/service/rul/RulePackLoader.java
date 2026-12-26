package com.codesentry.service.rul;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.codesentry.common.util.IdGen;
import com.codesentry.common.util.JsonUtil;
import com.codesentry.dao.entity.RuleDefinition;
import com.codesentry.dao.entity.RulePack;
import com.codesentry.dao.entity.RulePackItem;
import com.codesentry.dao.entity.RuleSet;
import com.codesentry.dao.entity.RuleSetItem;
import com.codesentry.dao.mapper.RuleDefinitionMapper;
import com.codesentry.dao.mapper.RulePackItemMapper;
import com.codesentry.dao.mapper.RulePackMapper;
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
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 基线规则包加载器：把 classpath 下 rules/cs-baseline-v2.json 的规则写入规则库。
 *
 * <p>规则包仅包含公开来源（OWASP/CWE 常见项）的标准规则。可正则化的规则由内置引擎与
 * Semgrep 执行；无法正则化的分类以 type=manual 登记，供人工复核清单使用，不参与自动扫描。</p>
 *
 * <p>幂等：按 rule_id 判重，已存在则跳过，便于用户在界面调整规则后不被覆盖。</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class RulePackLoader implements ApplicationRunner {

    private static final String PACK_PATH = "rules/cs-baseline-v2.json";
    private static final String DEFAULT_RULE_SET_CODE = "RS-DEFAULT-ALL";

    private final RuleDefinitionMapper ruleDefinitionMapper;
    private final RuleSetMapper ruleSetMapper;
    private final RuleSetItemMapper ruleSetItemMapper;
    private final RulePackMapper rulePackMapper;
    private final RulePackItemMapper rulePackItemMapper;

    /** 是否启用基线规则包加载，默认开启。 */
    @Value("${codesentry.engine.seed-rule-pack:true}")
    private boolean enabled;

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            return;
        }
        try {
            int[] result = load();
            if (result[0] > 0 || result[1] > 0) {
                log.info("基线规则包加载完成：新增规则 {} 条，补入默认规则集 {} 条", result[0], result[1]);
            }
        } catch (RuntimeException e) {
            log.warn("基线规则包加载失败（不影响启动）：{}", e.getMessage());
        }
    }

    /** 执行加载，返回 [新增规则数, 补入规则集数]。 */
    public int[] load() {
        JsonNode root = readPack();
        if (root == null) {
            return new int[]{0, 0};
        }
        String packCode = root.path("packCode").asText("CS-BASELINE-V2");
        String packName = root.path("packName").asText("基线规则包");
        String version = root.path("version").asText("2.0.0");
        Long packId = ensurePack(packCode, packName, version, root.path("description").asText(""));

        Long ruleSetId = defaultRuleSetId();
        int inserted = 0;
        int bound = 0;
        for (JsonNode node : root.path("rules")) {
            String ruleId = node.path("ruleId").asText("");
            if (ruleId.isBlank()) {
                continue;
            }
            boolean exists = ruleDefinitionMapper.selectCount(new LambdaQueryWrapper<RuleDefinition>()
                    .eq(RuleDefinition::getRuleId, ruleId)) > 0;
            Long definitionId;
            if (!exists) {
                RuleDefinition definition = new RuleDefinition();
                definition.setId(IdGen.nextId());
                definition.setRuleId(ruleId);
                definition.setName(node.path("name").asText(ruleId));
                definition.setEngineCode("semgrep");
                definition.setLanguage(node.path("language").asText("OTHER"));
                definition.setCategory(node.path("category").asText("SECURITY"));
                definition.setSeverity(node.path("severity").asText("MEDIUM"));
                String cwe = node.path("cweId").asText("");
                definition.setCweId(cwe.isBlank() ? null : cwe);
                definition.setDescription(truncate(node.path("description").asText(""), 900));
                definition.setRemediation(truncate(node.path("remediation").asText(""), 900));
                definition.setPatternJson(node.path("patternJson").asText(null));
                definition.setStatus(1);
                definition.setBuiltin(1);
                definition.setPackId(packId);
                ruleDefinitionMapper.insert(definition);
                inserted++;
                definitionId = definition.getId();
            } else {
                RuleDefinition existing = ruleDefinitionMapper.selectOne(
                        new LambdaQueryWrapper<RuleDefinition>()
                                .eq(RuleDefinition::getRuleId, ruleId).last("limit 1"));
                definitionId = existing == null ? null : existing.getId();
            }
            if (ruleSetId != null && bindToSet(ruleSetId, ruleId)) {
                bound++;
            }
            linkPack(packId, ruleId, node);
        }
        return new int[]{inserted, bound};
    }

    private JsonNode readPack() {
        try (InputStream in = new ClassPathResource(PACK_PATH).getInputStream()) {
            return JsonUtil.mapper().readTree(in);
        } catch (Exception e) {
            log.debug("未找到基线规则包 {}：{}", PACK_PATH, e.getMessage());
            return null;
        }
    }

    /** 规则包主记录：同 packCode 只保留一条，版本变化时更新。 */
    private Long ensurePack(String code, String name, String version, String description) {
        RulePack pack = rulePackMapper.selectOne(new LambdaQueryWrapper<RulePack>()
                .eq(RulePack::getPackCode, code).last("limit 1"));
        if (pack != null) {
            if (!version.equals(pack.getVersion())) {
                pack.setVersion(version);
                pack.setUpdatedAt(LocalDateTime.now());
                rulePackMapper.updateById(pack);
            }
            return pack.getId();
        }
        RulePack created = new RulePack();
        created.setId(IdGen.nextId());
        created.setPackCode(code);
        created.setPackName(name);
        created.setVersion(version);
        created.setRemark(truncate(description, 500));
        created.setPackType("BASELINE");
        created.setSource("BUILTIN");
        created.setItemCount(0);
        created.setStatus("ACTIVE");
        rulePackMapper.insert(created);
        return created.getId();
    }

    private Long defaultRuleSetId() {
        RuleSet set = ruleSetMapper.selectOne(new LambdaQueryWrapper<RuleSet>()
                .eq(RuleSet::getCode, DEFAULT_RULE_SET_CODE).last("limit 1"));
        return set == null ? null : set.getId();
    }

    /** 把规则绑入默认规则集；已绑定返回 false。 */
    private boolean bindToSet(Long ruleSetId, String ruleId) {
        Long exists = ruleSetItemMapper.selectCount(new LambdaQueryWrapper<RuleSetItem>()
                .eq(RuleSetItem::getRuleSetId, ruleSetId)
                .eq(RuleSetItem::getRuleId, ruleId));
        if (exists != null && exists > 0) {
            return false;
        }
        RuleSetItem item = new RuleSetItem();
        item.setId(IdGen.nextId());
        item.setRuleSetId(ruleSetId);
        item.setRuleId(ruleId);
        item.setEnabled(1);
        ruleSetItemMapper.insert(item);
        return true;
    }

    /** 记录规则包条目，便于规则包版本回滚。 */
    private void linkPack(Long packId, String ruleId, JsonNode node) {
        if (packId == null) {
            return;
        }
        Long exists = rulePackItemMapper.selectCount(new LambdaQueryWrapper<RulePackItem>()
                .eq(RulePackItem::getPackId, packId)
                .eq(RulePackItem::getRuleId, ruleId));
        if (exists != null && exists > 0) {
            return;
        }
        RulePackItem item = new RulePackItem();
        item.setId(IdGen.nextId());
        item.setPackId(packId);
        item.setRuleId(ruleId);
        item.setRuleName(node.path("name").asText(ruleId));
        item.setLanguage(node.path("language").asText("OTHER"));
        item.setCategory(node.path("category").asText("SECURITY"));
        item.setSeverity(node.path("severity").asText("MEDIUM"));
        item.setAction("UPSERT");
        item.setPayloadJson(truncate(node.toString(), 2000));
        rulePackItemMapper.insert(item);
    }

    private static String truncate(String text, int max) {
        if (text == null) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max);
    }
}
