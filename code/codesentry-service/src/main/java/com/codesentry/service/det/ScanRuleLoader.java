package com.codesentry.service.det;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.codesentry.common.enums.Enums;
import com.codesentry.common.util.JsonUtil;
import com.codesentry.dao.entity.RuleDefinition;
import com.codesentry.dao.entity.RuleParam;
import com.codesentry.dao.entity.RuleSet;
import com.codesentry.dao.entity.RuleSetItem;
import com.codesentry.dao.entity.SysProject;
import com.codesentry.dao.mapper.RuleDefinitionMapper;
import com.codesentry.dao.mapper.RuleParamMapper;
import com.codesentry.dao.mapper.RuleSetItemMapper;
import com.codesentry.dao.mapper.RuleSetMapper;
import com.codesentry.dao.mapper.SysProjectMapper;
import com.codesentry.engine.RuleSpec;
import com.codesentry.engine.builtin.BuiltinRuleCatalog;
import com.codesentry.engine.builtin.Hashing;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 规则加载器：按项目绑定的规则集装配生效规则，合并规则级与规则集级参数覆盖，并生成规则快照。
 * <p>未绑定规则集时使用全局默认规则集；库中无可用规则时降级到内置规则目录，保证扫描不空转。</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ScanRuleLoader {

    private final RuleDefinitionMapper ruleDefinitionMapper;
    private final RuleSetMapper ruleSetMapper;
    private final RuleSetItemMapper ruleSetItemMapper;
    private final RuleParamMapper ruleParamMapper;
    private final SysProjectMapper sysProjectMapper;

    /** 加载项目生效规则。 */
    // add by ydlixd 20261210 原问题：@Transactional 未显式声明 rollbackFor，异常时回滚策略依赖默认值；现改为：load 为纯只读查询（仅 select），保留 readOnly=true 并显式声明 rollbackFor = Exception.class 对齐全局事务约定，无写操作，回滚语义不变
    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public LoadedRules load(Long projectId) {
        RuleSet ruleSet = resolveRuleSet(projectId);
        Map<String, RuleSetItem> itemIndex = new HashMap<>();
        List<RuleDefinition> definitions;
        if (ruleSet != null) {
            List<RuleSetItem> items = ruleSetItemMapper.selectList(new LambdaQueryWrapper<RuleSetItem>()
                    .eq(RuleSetItem::getRuleSetId, ruleSet.getId())
                    .eq(RuleSetItem::getEnabled, 1)
                    .orderByAsc(RuleSetItem::getSortNo));
            for (RuleSetItem item : items) {
                if (item.getRuleId() != null) {
                    itemIndex.put(item.getRuleId(), item);
                }
            }
            if (itemIndex.isEmpty()) {
                definitions = selectEnabledDefinitions();
            } else {
                definitions = ruleDefinitionMapper.selectList(new LambdaQueryWrapper<RuleDefinition>()
                        .eq(RuleDefinition::getStatus, 1)
                        .in(RuleDefinition::getRuleId, itemIndex.keySet()));
            }
        } else {
            definitions = selectEnabledDefinitions();
        }

        Map<String, Map<String, String>> paramIndex = new HashMap<>();
        loadParams(ruleSet == null ? null : ruleSet.getId(), paramIndex);

        List<RuleSpec> rules = new ArrayList<>();
        for (RuleDefinition definition : definitions) {
            RuleSpec spec = toRuleSpec(definition, itemIndex.get(definition.getRuleId()),
                    paramIndex.get(definition.getRuleId()));
            if (spec != null) {
                rules.add(spec);
            }
        }
        if (rules.isEmpty()) {
            log.warn("项目 {} 未加载到可用规则，降级使用内置规则目录", projectId);
            rules = new ArrayList<>(BuiltinRuleCatalog.defaults());
        }
        return new LoadedRules(rules, buildSnapshot(ruleSet, rules), ruleSet == null ? null : ruleSet.getId());
    }

    /** 解析项目绑定的规则集，未绑定则取全局默认规则集。 */
    private RuleSet resolveRuleSet(Long projectId) {
        if (projectId != null) {
            SysProject project = sysProjectMapper.selectById(projectId);
            if (project != null && project.getRuleSetId() != null) {
                RuleSet bound = ruleSetMapper.selectById(project.getRuleSetId());
                if (bound != null) {
                    return bound;
                }
            }
        }
        List<RuleSet> defaults = ruleSetMapper.selectList(new LambdaQueryWrapper<RuleSet>()
                .eq(RuleSet::getIsDefault, 1)
                .eq(RuleSet::getStatus, 1)
                .orderByDesc(RuleSet::getCreatedAt));
        return defaults.isEmpty() ? null : defaults.get(0);
    }

    /** 查询全部启用规则。 */
    private List<RuleDefinition> selectEnabledDefinitions() {
        return ruleDefinitionMapper.selectList(new LambdaQueryWrapper<RuleDefinition>()
                .eq(RuleDefinition::getStatus, 1)
                .orderByAsc(RuleDefinition::getId));
    }

    /** 加载规则级与规则集级参数覆盖，规则集级优先。 */
    private void loadParams(Long ruleSetId, Map<String, Map<String, String>> target) {
        List<RuleParam> ruleLevel = ruleParamMapper.selectList(new LambdaQueryWrapper<RuleParam>()
                .isNull(RuleParam::getRuleSetId));
        for (RuleParam param : ruleLevel) {
            applyParam(target, param);
        }
        if (ruleSetId != null) {
            List<RuleParam> setLevel = ruleParamMapper.selectList(new LambdaQueryWrapper<RuleParam>()
                    .eq(RuleParam::getRuleSetId, ruleSetId));
            for (RuleParam param : setLevel) {
                applyParam(target, param);
            }
        }
    }

    /** 记录单个参数覆盖。 */
    private void applyParam(Map<String, Map<String, String>> target, RuleParam param) {
        if (param.getRuleId() == null || param.getParamKey() == null) {
            return;
        }
        target.computeIfAbsent(param.getRuleId(), key -> new LinkedHashMap<>())
                .put(param.getParamKey(), param.getParamValue());
    }

    /** 规则定义转引擎规则规格，合并参数与等级覆盖。 */
    private RuleSpec toRuleSpec(RuleDefinition definition, RuleSetItem item, Map<String, String> params) {
        if (definition == null || definition.getPatternJson() == null || definition.getPatternJson().isBlank()) {
            return null;
        }
        Map<String, String> merged = new LinkedHashMap<>();
        mergeJson(merged, definition.getDefaultParams());
        if (params != null) {
            merged.putAll(params);
        }
        if (item != null) {
            mergeJson(merged, item.getParamOverride());
        }
        String severity = definition.getSeverity();
        if (item != null && item.getSeverityOverride() != null
                && Enums.Severity.valid(item.getSeverityOverride())) {
            severity = item.getSeverityOverride().trim().toUpperCase();
        }
        return RuleSpec.builder()
                .ruleId(definition.getRuleId())
                .name(definition.getName())
                .language(definition.getLanguage())
                .category(definition.getCategory())
                .severity(severity)
                .engineCode(definition.getEngineCode())
                .cweId(definition.getCweId())
                .description(definition.getDescription())
                .remediation(definition.getRemediation())
                .patternJson(definition.getPatternJson())
                .params(merged)
                .build();
    }

    /** 合并 JSON 形式的默认参数。 */
    private void mergeJson(Map<String, String> target, String json) {
        if (json == null || json.isBlank()) {
            return;
        }
        try {
            Map<String, Object> parsed = JsonUtil.fromJson(json, new TypeReference<Map<String, Object>>() {
            });
            if (parsed == null) {
                return;
            }
            parsed.forEach((key, value) -> target.put(key, value == null ? null : String.valueOf(value)));
        } catch (RuntimeException e) {
            log.debug("忽略非法规则参数 JSON：{}", json);
        }
    }

    /** 生成规则快照（含 SHA-256 汇总哈希），写入 scan_run.rule_snapshot_json。 */
    private String buildSnapshot(RuleSet ruleSet, List<RuleSpec> rules) {
        List<String> ruleIds = rules.stream().map(RuleSpec::getRuleId).toList();
        Map<String, Object> hashInput = new LinkedHashMap<>();
        hashInput.put("ruleSetId", ruleSet == null ? 0L : ruleSet.getId());
        hashInput.put("rules", ruleIds);
        String hash = Hashing.sha256Hex(JsonUtil.toJson(hashInput));
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("hash", hash);
        snapshot.put("ruleSetId", ruleSet == null ? null : ruleSet.getId());
        snapshot.put("ruleSetCode", ruleSet == null ? null : ruleSet.getCode());
        snapshot.put("ruleCount", rules.size());
        snapshot.put("rules", ruleIds);
        return JsonUtil.toJson(snapshot);
    }

    /** 加载结果：生效规则、快照 JSON 与规则集 ID。 */
    @Getter
    public static class LoadedRules {

        /** 生效规则。 */
        private final List<RuleSpec> rules;

        /** 规则快照 JSON。 */
        private final String snapshotJson;

        /** 生效规则集 ID，可能为空。 */
        private final Long ruleSetId;

        public LoadedRules(List<RuleSpec> rules, String snapshotJson, Long ruleSetId) {
            this.rules = rules;
            this.snapshotJson = snapshotJson;
            this.ruleSetId = ruleSetId;
        }
    }
}
