package com.codesentry.service.rul;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codesentry.common.api.PageResult;
import com.codesentry.common.enums.Enums;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.security.UserContext;
import com.codesentry.common.util.IdGen;
import com.codesentry.common.util.JsonUtil;
import com.codesentry.dao.entity.RuleChangeLog;
import com.codesentry.dao.entity.RuleDefinition;
import com.codesentry.dao.entity.RuleParam;
import com.codesentry.dao.mapper.RuleChangeLogMapper;
import com.codesentry.dao.mapper.RuleDefinitionMapper;
import com.codesentry.dao.mapper.RuleParamMapper;
import com.codesentry.engine.builtin.BuiltinRegexEngine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 规则服务：规则分页查询、详情、启停与参数更新、自定义正则规则创建，所有变更写 rule_change_log。
 * <p>自定义规则创建与检测模式变更必须通过正则校验（CS-RUL-6003），防止非法表达式进入扫描链路。</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RuleService {

    /** 规则名称最大长度。 */
    private static final int MAX_NAME_LENGTH = 128;

    /** 规则 ID 允许的字符。 */
    private static final String RULE_ID_PATTERN = "^[A-Za-z0-9_-]{3,48}$";

    private final RuleDefinitionMapper ruleDefinitionMapper;
    private final RuleParamMapper ruleParamMapper;
    private final RuleChangeLogMapper ruleChangeLogMapper;

    /** 分页查询规则。 */
    public PageResult<RuleDefinition> page(RuleQuery query) {
        RuleQuery condition = query == null ? new RuleQuery() : query;
        LambdaQueryWrapper<RuleDefinition> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(hasText(condition.getLanguage()), RuleDefinition::getLanguage,
                normalizeUpper(condition.getLanguage()));
        // 多维度以逗号分隔存储，因此按"包含"匹配（FIND_IN_SET 兼容单值历史数据）
        // add by ydlixd 20261210 已核对：项目数据源固定为 MySQL 8（application.yml 使用 com.mysql.cj.jdbc.Driver），FIND_IN_SET 为 MySQL 原生函数，与项目方言一致；改为 LIKE 会改变多值匹配语义，故不改（扫描误报）
        if (hasText(condition.getCategory())) {
            String category = normalizeUpper(condition.getCategory());
            wrapper.apply("FIND_IN_SET({0}, category)", category);
        }
        wrapper.eq(hasText(condition.getSeverity()), RuleDefinition::getSeverity,
                normalizeUpper(condition.getSeverity()));
        wrapper.eq(hasText(condition.getEngineCode()), RuleDefinition::getEngineCode,
                trimToNull(condition.getEngineCode()));
        wrapper.eq(condition.getStatus() != null, RuleDefinition::getStatus, condition.getStatus());
        String keyword = trimToNull(condition.getKeyword());
        if (keyword != null) {
            wrapper.and(w -> w.like(RuleDefinition::getRuleId, keyword)
                    .or().like(RuleDefinition::getName, keyword)
                    .or().like(RuleDefinition::getDescription, keyword));
        }
        wrapper.orderByAsc(RuleDefinition::getRuleId);
        Page<RuleDefinition> paged = ruleDefinitionMapper.selectPage(
                new Page<>(condition.getPage(), condition.getSize()), wrapper);
        return PageResult.of(paged.getTotal(), (int) paged.getCurrent(), (int) paged.getSize(),
                paged.getRecords());
    }

    /** 查询规则详情，支持数字主键或规则 ID。 */
    public RuleDefinition detail(String ruleRef) {
        return resolve(ruleRef);
    }

    /** 查询规则参数覆盖列表。 */
    public List<RuleParam> params(String ruleRef) {
        RuleDefinition definition = resolve(ruleRef);
        return ruleParamMapper.selectList(new LambdaQueryWrapper<RuleParam>()
                .eq(RuleParam::getRuleId, definition.getRuleId())
                .isNull(RuleParam::getRuleSetId)
                .orderByAsc(RuleParam::getParamKey));
    }

    /** 更新规则（启停、等级、检测模式与参数），并写变更记录。 */
    @Transactional(rollbackFor = Exception.class)
    public RuleDefinition update(String ruleRef, RuleUpdateCommand command) {
        if (command == null) {
            throw BizException.invalid("规则更新内容不能为空");
        }
        RuleDefinition definition = resolve(ruleRef);
        String before = JsonUtil.toJson(definition);

        if (hasText(command.getName())) {
            String name = command.getName().trim();
            if (name.length() > MAX_NAME_LENGTH) {
                throw BizException.of(ErrorCodes.RUL_PARAM_INVALID, "规则名称不能超过 " + MAX_NAME_LENGTH + " 个字符");
            }
            definition.setName(name);
        }
        if (hasText(command.getSeverity())) {
            if (!Enums.Severity.valid(command.getSeverity())) {
                throw BizException.of(ErrorCodes.RUL_PARAM_INVALID, "风险等级不合法：" + command.getSeverity());
            }
            definition.setSeverity(normalizeUpper(command.getSeverity()));
        }
        if (hasText(command.getCategory())) {
            String category = normalizeUpper(command.getCategory());
            if (!validCategory(category)) {
                throw BizException.of(ErrorCodes.RUL_PARAM_INVALID, "检测维度不合法：" + command.getCategory());
            }
            definition.setCategory(category);
        }
        if (command.getDescription() != null) {
            definition.setDescription(command.getDescription());
        }
        if (command.getRemediation() != null) {
            definition.setRemediation(command.getRemediation());
        }
        if (hasText(command.getPatternJson())) {
            RegexValidator.validatePatternJson(command.getPatternJson());
            definition.setPatternJson(command.getPatternJson().trim());
        }
        if (command.getStatus() != null) {
            if (command.getStatus() != 0 && command.getStatus() != 1) {
                throw BizException.of(ErrorCodes.RUL_PARAM_INVALID, "启停状态只能为 0 或 1");
            }
            definition.setStatus(command.getStatus());
        }
        definition.setVersion((definition.getVersion() == null ? 0 : definition.getVersion()) + 1);
        ruleDefinitionMapper.updateById(definition);

        if (command.getParams() != null) {
            replaceParams(definition.getRuleId(), command.getParams());
        }
        String after = JsonUtil.toJson(definition);
        writeChangeLog(definition.getRuleId(), "UPDATE", before, after, command.getReason());
        return definition;
    }

    /** 创建自定义正则规则，规则 ID 可指定或自动生成。 */
    @Transactional(rollbackFor = Exception.class)
    public RuleDefinition create(RuleCreateCommand command) {
        if (command == null || !hasText(command.getName())) {
            throw BizException.of(ErrorCodes.RUL_PARAM_INVALID, "规则名称不能为空");
        }
        String name = command.getName().trim();
        if (name.length() > MAX_NAME_LENGTH) {
            throw BizException.of(ErrorCodes.RUL_PARAM_INVALID, "规则名称不能超过 " + MAX_NAME_LENGTH + " 个字符");
        }
        String category = normalizeCategories(command.getCategories(), command.getCategory());
        String severity = normalizeUpper(hasText(command.getSeverity()) ? command.getSeverity() : "MEDIUM");
        if (!Enums.Severity.valid(severity)) {
            throw BizException.of(ErrorCodes.RUL_PARAM_INVALID, "风险等级不合法：" + command.getSeverity());
        }
        String language = normalizeLanguage(command.getLanguage());
        String patternJson = buildPatternJson(command);
        RegexValidator.validatePatternJson(patternJson);

        String ruleId = hasText(command.getRuleId()) ? command.getRuleId().trim() : nextCustomRuleId();
        if (!ruleId.matches(RULE_ID_PATTERN)) {
            throw BizException.of(ErrorCodes.RUL_PARAM_INVALID,
                    "规则 ID 仅支持字母、数字、下划线与中划线，长度 3-48");
        }
        Long exists = ruleDefinitionMapper.selectCount(new LambdaQueryWrapper<RuleDefinition>()
                .eq(RuleDefinition::getRuleId, ruleId));
        if (exists != null && exists > 0) {
            throw BizException.of(ErrorCodes.RUL_PARAM_INVALID, "规则 ID 已存在：" + ruleId);
        }

        RuleDefinition definition = new RuleDefinition();
        definition.setId(IdGen.nextId());
        definition.setRuleId(ruleId);
        definition.setName(name);
        definition.setEngineCode(BuiltinRegexEngine.ENGINE_CODE);
        definition.setLanguage(language);
        definition.setCategory(category);
        definition.setSeverity(severity);
        definition.setCweId(trimToNull(command.getCweId()));
        definition.setDescription(command.getDescription());
        definition.setRemediation(command.getRemediation());
        definition.setPatternJson(patternJson);
        definition.setDefaultParams(command.getParams() == null || command.getParams().isEmpty()
                ? null
                : JsonUtil.toJson(command.getParams()));
        definition.setBuiltin(0);
        definition.setStatus(1);
        definition.setVersion(1);
        ruleDefinitionMapper.insert(definition);

        if (command.getParams() != null) {
            replaceParams(ruleId, command.getParams());
        }
        writeChangeLog(ruleId, "CREATE", null, JsonUtil.toJson(definition), command.getReason());
        return definition;
    }

    /** 组装自定义规则的检测模式 JSON。 */
    private String buildPatternJson(RuleCreateCommand command) {
        if (hasText(command.getPatternJson())) {
            return command.getPatternJson().trim();
        }
        RegexValidator.validateRegex(command.getPattern());
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("type", "regex");
        node.put("pattern", command.getPattern().trim());
        if (hasText(command.getFlags())) {
            node.put("flags", command.getFlags().trim());
        }
        node.put("message", hasText(command.getMessage()) ? command.getMessage().trim()
                : command.getName().trim() + " 命中");
        return JsonUtil.toJson(node);
    }

    /** 生成自定义规则 ID：CS-CUSTOM-nnn。 */
    private String nextCustomRuleId() {
        for (int sequence = 1; sequence <= 9999; sequence++) {
            String candidate = "CS-CUSTOM-" + String.format("%03d", sequence);
            Long exists = ruleDefinitionMapper.selectCount(new LambdaQueryWrapper<RuleDefinition>()
                    .eq(RuleDefinition::getRuleId, candidate));
            if (exists == null || exists == 0) {
                return candidate;
            }
        }
        throw BizException.of(ErrorCodes.RUL_PARAM_INVALID, "自定义规则数量已达上限");
    }

    /** 替换规则级参数覆盖。 */
    private void replaceParams(String ruleId, Map<String, String> params) {
        ruleParamMapper.delete(new LambdaQueryWrapper<RuleParam>()
                .eq(RuleParam::getRuleId, ruleId)
                .isNull(RuleParam::getRuleSetId));
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (!hasText(entry.getKey())) {
                throw BizException.of(ErrorCodes.RUL_PARAM_INVALID, "参数名不能为空");
            }
            RuleParam param = new RuleParam();
            param.setId(IdGen.nextId());
            param.setRuleId(ruleId);
            param.setRuleSetId(null);
            param.setParamKey(entry.getKey().trim());
            param.setParamValue(entry.getValue());
            param.setValueType("STRING");
            param.setDescription("界面配置参数");
            ruleParamMapper.insert(param);
        }
    }

    /** 写规则变更记录。 */
    private void writeChangeLog(String ruleId, String changeType, String before, String after, String reason) {
        RuleChangeLog log = new RuleChangeLog();
        log.setId(IdGen.nextId());
        log.setRuleId(ruleId);
        log.setChangeType(changeType);
        log.setBeforeValue(before);
        log.setAfterValue(after);
        log.setOperatorId(UserContext.currentUserId());
        log.setOperatorName(truncate(UserContext.currentUsername(), 64));
        log.setReason(truncate(reason, 500));
        ruleChangeLogMapper.insert(log);
    }

    /** 按字段长度裁剪文本。 */
    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() > maxLength ? value.substring(0, maxLength) : value;
    }

    /** 解析规则，支持数字主键与规则 ID。 */
    private RuleDefinition resolve(String ruleRef) {
        String ref = trimToNull(ruleRef);
        if (ref == null) {
            throw BizException.of(ErrorCodes.RUL_NOT_FOUND, "规则 ID 不能为空");
        }
        RuleDefinition definition = null;
        if (ref.matches("\\d+") && ref.length() < 19) {
            definition = ruleDefinitionMapper.selectById(Long.parseLong(ref));
        }
        if (definition == null) {
            List<RuleDefinition> list = ruleDefinitionMapper.selectList(new LambdaQueryWrapper<RuleDefinition>()
                    .eq(RuleDefinition::getRuleId, ref));
            if (!list.isEmpty()) {
                definition = list.get(0);
            }
        }
        if (definition == null) {
            throw BizException.of(ErrorCodes.RUL_NOT_FOUND, "规则不存在：" + ref);
        }
        return definition;
    }

    /** 校验检测维度枚举。 */
    /**
     * 归一多选检测维度：去重、转大写、校验合法性，落库为逗号分隔。
     * 未传多选时回退到单值 category，默认 SECURITY。
     */
    private String normalizeCategories(java.util.List<String> categories, String single) {
        java.util.List<String> values = new java.util.ArrayList<>();
        if (categories != null) {
            for (String item : categories) {
                if (hasText(item)) {
                    values.add(normalizeUpper(item.trim()));
                }
            }
        }
        if (values.isEmpty() && hasText(single)) {
            for (String part : single.split(",")) {
                if (hasText(part)) {
                    values.add(normalizeUpper(part.trim()));
                }
            }
        }
        if (values.isEmpty()) {
            values.add("SECURITY");
        }
        java.util.LinkedHashSet<String> unique = new java.util.LinkedHashSet<>(values);
        for (String value : unique) {
            if (!validCategory(value)) {
                throw BizException.of(ErrorCodes.RUL_PARAM_INVALID, "检测维度不合法：" + value);
            }
        }
        return String.join(",", unique);
    }

    private boolean validCategory(String category) {
        for (Enums.Category item : Enums.Category.values()) {
            if (item.name().equals(category)) {
                return true;
            }
        }
        return false;
    }

    /** 语言归一化，非法值归 OTHER。 */
    private String normalizeLanguage(String language) {
        String value = normalizeUpper(language);
        if (value == null) {
            return "OTHER";
        }
        for (Enums.Language item : Enums.Language.values()) {
            if (item.name().equals(value)) {
                return value;
            }
        }
        if ("ANY".equals(value)) {
            return "OTHER";
        }
        throw BizException.of(ErrorCodes.RUL_PARAM_INVALID, "语言不合法：" + language);
    }

    /** 大写归一化。 */
    private String normalizeUpper(String value) {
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

    /** 规则 ID 列表对应的规则参数（供规则集视图复用）。 */
    public List<RuleParam> paramsOf(List<String> ruleIds) {
        if (ruleIds == null || ruleIds.isEmpty()) {
            return new ArrayList<>();
        }
        return ruleParamMapper.selectList(new LambdaQueryWrapper<RuleParam>()
                .in(RuleParam::getRuleId, ruleIds)
                .isNull(RuleParam::getRuleSetId));
    }
}
