package com.codesentry.service.rul;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.codesentry.common.enums.Enums;
import com.codesentry.common.util.IdGen;
import com.codesentry.common.util.JsonUtil;
import com.codesentry.dao.entity.RuleDefinition;
import com.codesentry.dao.entity.RuleSet;
import com.codesentry.dao.entity.RuleSetItem;
import com.codesentry.dao.mapper.RuleDefinitionMapper;
import com.codesentry.dao.mapper.RuleSetItemMapper;
import com.codesentry.dao.mapper.RuleSetMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * skills 规则导入：把标准技能文档（Markdown）解析为规则明细写入规则库。
 *
 * <p>支持两种常见格式：</p>
 * <ul>
 *   <li>分类小节：{@code ### SQL注入：MyBatis（高危；高75 / 中0）} + 风险/修复建议条目</li>
 *   <li>分类表格：{@code | 一级分类 | 二级分类 | 低危数 | 修复要点 |}</li>
 * </ul>
 *
 * <p>导入的规则以 {@code type=manual} 登记：有风险描述与整改建议，但没有可执行正则，
 * 因此不参与自动扫描，作为人工复核清单使用；如后续补充正则，可在规则库中编辑升级。</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SkillRuleImporter {

    /** 小节标题：### 名称（高危；高1 / 中2） */
    private static final Pattern SECTION = Pattern.compile("^###\\s+(.+?)\\s*(?:（(高|中|低)危[；;](.*?)）)?\\s*$");

    /** 表格行：| 一级 | 二级 | 数量 | 要点 | */
    private static final Pattern TABLE_ROW = Pattern.compile("^\\|([^|]+)\\|([^|]+)\\|([^|]*)\\|([^|]*)\\|?\\s*$");

    private static final int MAX_RULES_PER_IMPORT = 500;

    /** 导入规则默认归入的规则集编码（对应界面「项目自定义」分组）。 */
    private static final String IMPORT_RULE_SET_CODE = "RS-CUSTOM-IMPORTED";

    /** 默认规则集名称。 */
    private static final String IMPORT_RULE_SET_NAME = "项目自定义规则集";

    private final RuleDefinitionMapper ruleDefinitionMapper;
    private final RuleSetMapper ruleSetMapper;
    private final RuleSetItemMapper ruleSetItemMapper;

    /**
     * 导入结果。
     *
     * @param total   解析出的条目数
     * @param created 新增规则数
     * @param skipped 已存在而跳过数
     * @param preview 前 20 条预览
     */
    public record ImportResult(int total, int created, int skipped, List<Map<String, String>> preview) {
    }

    /**
     * 解析并导入。
     *
     * @param content     技能文档 Markdown 全文
     * @param ruleSetCode 可选：导入后自动绑定到的规则集编码
     * @param category    检测维度，默认 SECURITY
     * @param language    语言，默认 JAVA
     */
    @Transactional(rollbackFor = Exception.class)
    public ImportResult importFromMarkdown(String content, String ruleSetCode, String category, String language) {
        // 入口日志：便于排查"前端报网络异常但后端是否真的收到请求"
        log.info("skills 导入请求：文档 {} 字符，规则集 {}，维度 {}，语言 {}",
                content == null ? 0 : content.length(),
                ruleSetCode == null ? "-" : ruleSetCode,
                category == null ? "-" : category,
                language == null ? "-" : language);
        List<Map<String, String>> parsed = parse(content);
        log.info("skills 导入解析出 {} 条候选规则", parsed.size());
        if (parsed.isEmpty()) {
            return new ImportResult(0, 0, 0, List.of());
        }
        String dim = category == null || category.isBlank() ? "SECURITY" : category.toUpperCase(Locale.ROOT);
        String lang = language == null || language.isBlank() ? "JAVA" : language.toUpperCase(Locale.ROOT);
        Long ruleSetId = resolveRuleSet(ruleSetCode);
        if (ruleSetId == null) {
            // 未指定规则集时默认落到「项目自定义」，与界面分组一致
            ruleSetId = ensureImportRuleSet();
        }

        // 一次性载入已有规则名与规则 ID，避免逐条 count 查询（大文档时是关键耗时）
        java.util.Set<String> existingNames = new java.util.HashSet<>();
        java.util.Set<String> existingIds = new java.util.HashSet<>();
        for (RuleDefinition rule : ruleDefinitionMapper.selectList(null)) {
            if (rule.getName() != null) {
                existingNames.add(rule.getName());
            }
            if (rule.getRuleId() != null) {
                existingIds.add(rule.getRuleId());
            }
        }
        int created = 0;
        int skipped = 0;
        List<Map<String, String>> preview = new ArrayList<>();
        int seq = 0;
        for (Map<String, String> item : parsed) {
            seq++;
            String name = item.get("name");
            String ruleId = "CS-SKILL-IMP-" + String.format("%04d", seq);
            // 同名规则已存在则跳过，避免重复导入
            if (existingNames.contains(name)) {
                skipped++;
                continue;
            }
            while (existingIds.contains(ruleId)) {
                seq++;
                ruleId = "CS-SKILL-IMP-" + String.format("%04d", seq);
            }
            existingIds.add(ruleId);
            existingNames.add(name);
            RuleDefinition definition = new RuleDefinition();
            definition.setId(IdGen.nextId());
            definition.setRuleId(ruleId);
            definition.setName(truncate(name, 128));
            definition.setEngineCode("builtin");
            definition.setLanguage(lang);
            definition.setCategory(dim);
            definition.setSeverity(item.getOrDefault("severity", "MEDIUM"));
            definition.setDescription(truncate(item.get("risk"), 900));
            definition.setRemediation(truncate(item.get("suggestion"), 900));
            definition.setPatternJson(JsonUtil.toJson(Map.of(
                    "type", "manual",
                    "message", name + "（需人工复核）")));
            definition.setStatus(1);
            definition.setBuiltin(1);
            ruleDefinitionMapper.insert(definition);
            created++;
            if (ruleSetId != null) {
                bind(ruleSetId, ruleId);
            }
            if (preview.size() < 20) {
                Map<String, String> row = new LinkedHashMap<>();
                row.put("ruleId", ruleId);
                row.put("name", name);
                row.put("severity", definition.getSeverity());
                row.put("category", dim);
                preview.add(row);
            }
            if (seq >= MAX_RULES_PER_IMPORT) {
                break;
            }
        }
        log.info("skills 导入完成：解析 {} 条，新增 {} 条，跳过 {} 条", parsed.size(), created, skipped);
        return new ImportResult(parsed.size(), created, skipped, preview);
    }

    /** 解析 Markdown，抽取规则条目。 */
    public List<Map<String, String>> parse(String content) {
        List<Map<String, String>> items = new ArrayList<>();
        if (content == null || content.isBlank()) {
            return items;
        }
        String[] lines = content.split("\\r?\\n");
        Map<String, String> current = null;
        boolean inTable = false;
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) {
                continue;
            }
            // 表格格式
            if (line.startsWith("|")) {
                Matcher row = TABLE_ROW.matcher(line);
                if (row.matches()) {
                    String first = row.group(1).trim();
                    String second = row.group(2).trim();
                    String note = row.group(4).trim();
                    if (first.contains("一级分类") || first.startsWith("---") || second.startsWith("---")) {
                        inTable = true;
                        continue;
                    }
                    if (!second.isEmpty() && !note.isEmpty() && !second.startsWith("-")) {
                        items.add(build(second, levelOf(row.group(3).trim()), note, note));
                    }
                }
                continue;
            }
            inTable = false;
            Matcher section = SECTION.matcher(line);
            if (section.matches()) {
                current = build(section.group(1).trim(), section.group(2), "", "");
                items.add(current);
                continue;
            }
            if (current != null) {
                if (line.startsWith("- 风险：")) {
                    current.put("risk", line.substring("- 风险：".length()).trim());
                } else if (line.startsWith("- 报告修复建议：")) {
                    current.put("suggestion", line.substring("- 报告修复建议：".length()).trim());
                }
            }
        }
        return items;
    }

    private Map<String, String> build(String name, String level, String risk, String suggestion) {
        Map<String, String> item = new LinkedHashMap<>();
        item.put("name", name);
        item.put("severity", severityOf(level));
        item.put("risk", risk);
        item.put("suggestion", suggestion);
        return item;
    }

    /** 中文危级 → 平台等级。 */
    private String severityOf(String level) {
        if (level == null) {
            return "MEDIUM";
        }
        // add by ydlixd 20261210 已核对：本 switch 已含 default 分支（其它中文危级按中危），无需补充（扫描误报）
        return switch (level) {
            case "高" -> "HIGH";
            case "低" -> "LOW";
            default -> "MEDIUM";
        };
    }

    /** 表格的数量列无法判定危级时统一按中危处理，避免误判为高危阻塞。 */
    private String levelOf(String count) {
        try {
            int value = Integer.parseInt(count.replaceAll("\\D", ""));
            return value > 0 ? "中" : "低";
        } catch (RuntimeException e) {
            return "中";
        }
    }

    /** 确保「项目自定义规则集」存在（scope=PROJECT），返回其 ID。 */
    private Long ensureImportRuleSet() {
        RuleSet existing = ruleSetMapper.selectOne(new LambdaQueryWrapper<RuleSet>()
                .eq(RuleSet::getCode, IMPORT_RULE_SET_CODE).last("limit 1"));
        if (existing != null) {
            return existing.getId();
        }
        RuleSet created = new RuleSet();
        created.setId(IdGen.nextId());
        created.setCode(IMPORT_RULE_SET_CODE);
        created.setName(IMPORT_RULE_SET_NAME);
        created.setScope("PROJECT");
        created.setIsDefault(0);
        created.setVersion(1);
        created.setStatus(1);
        ruleSetMapper.insert(created);
        log.info("已创建导入规则的默认规则集：{}（{}）", IMPORT_RULE_SET_NAME, IMPORT_RULE_SET_CODE);
        return created.getId();
    }

    private Long resolveRuleSet(String ruleSetCode) {
        if (ruleSetCode == null || ruleSetCode.isBlank()) {
            return null;
        }
        RuleSet set = ruleSetMapper.selectOne(new LambdaQueryWrapper<RuleSet>()
                .eq(RuleSet::getCode, ruleSetCode).last("limit 1"));
        return set == null ? null : set.getId();
    }

    private void bind(Long ruleSetId, String ruleId) {
        Long exists = ruleSetItemMapper.selectCount(new LambdaQueryWrapper<RuleSetItem>()
                .eq(RuleSetItem::getRuleSetId, ruleSetId)
                .eq(RuleSetItem::getRuleId, ruleId));
        if (exists != null && exists > 0) {
            return;
        }
        RuleSetItem item = new RuleSetItem();
        item.setId(IdGen.nextId());
        item.setRuleSetId(ruleSetId);
        item.setRuleId(ruleId);
        item.setEnabled(1);
        ruleSetItemMapper.insert(item);
    }

    private static String truncate(String text, int max) {
        if (text == null) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max);
    }
}
