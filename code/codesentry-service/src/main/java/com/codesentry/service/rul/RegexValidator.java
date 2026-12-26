package com.codesentry.service.rul;

import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.util.JsonUtil;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 正则校验器：校验规则正则与 pattern_json 结构，非法时抛 CS-RUL-6003，避免坏规则进入检测链路。
 */
public final class RegexValidator {

    /** 单条表达式最大长度，防止超长模式拖慢扫描。 */
    private static final int MAX_PATTERN_LENGTH = 4000;

    private RegexValidator() {
    }

    /** 校验正则表达式合法性。 */
    public static void validateRegex(String pattern) {
        if (pattern == null || pattern.isBlank()) {
            throw BizException.of(ErrorCodes.RUL_REGEX_INVALID, "正则表达式不能为空");
        }
        if (pattern.length() > MAX_PATTERN_LENGTH) {
            throw BizException.of(ErrorCodes.RUL_REGEX_INVALID,
                    "正则表达式长度不能超过 " + MAX_PATTERN_LENGTH + " 个字符");
        }
        try {
            Pattern.compile(pattern);
        } catch (PatternSyntaxException e) {
            throw BizException.of(ErrorCodes.RUL_REGEX_INVALID,
                    "正则表达式非法：" + e.getDescription() + "（位置 " + e.getIndex() + "）");
        }
    }

    /**
     * 校验 pattern_json：object 按 type 校验字段，非 object 按纯正则校验。
     */
    public static void validatePatternJson(String patternJson) {
        if (patternJson == null || patternJson.isBlank()) {
            throw BizException.of(ErrorCodes.RUL_REGEX_INVALID, "检测模式不能为空");
        }
        String raw = patternJson.trim();
        JsonNode root;
        try {
            root = JsonUtil.mapper().readTree(raw);
        } catch (Exception e) {
            throw BizException.of(ErrorCodes.RUL_REGEX_INVALID, "检测模式 JSON 解析失败");
        }
        if (root == null || root.isNull()) {
            throw BizException.of(ErrorCodes.RUL_REGEX_INVALID, "检测模式不能为空");
        }
        if (!root.isObject()) {
            validateRegex(raw);
            return;
        }
        String type = root.path("type").asText("regex");
        // add by ydlixd 20261210 已核对：本 switch 已含 default 分支（不支持的模式抛业务异常），无需补充（扫描误报）
        switch (type) {
            case "regex" -> {
                validateRegex(root.path("pattern").asText(""));
                validateFlags(root.path("flags").asText(""));
            }
            case "keyword" -> {
                JsonNode keywords = root.path("keywords");
                if (!keywords.isArray() || keywords.isEmpty()) {
                    throw BizException.of(ErrorCodes.RUL_REGEX_INVALID, "关键字规则必须配置 keywords");
                }
                String mode = root.path("match").asText("contains");
                if (!"contains".equalsIgnoreCase(mode) && !"assignment".equalsIgnoreCase(mode)) {
                    throw BizException.of(ErrorCodes.RUL_REGEX_INVALID,
                            "关键字匹配方式仅支持 contains / assignment");
                }
                if (root.path("minLength").asInt(0) < 0) {
                    throw BizException.of(ErrorCodes.RUL_REGEX_INVALID, "minLength 不能为负数");
                }
            }
            case "metric" -> {
                JsonNode keywords = root.path("keywords");
                boolean hasKeywords = keywords.isArray() && !keywords.isEmpty();
                boolean hasMetric = !root.path("metric").asText("").isBlank();
                if (!hasKeywords && !hasMetric) {
                    throw BizException.of(ErrorCodes.RUL_REGEX_INVALID,
                            "度量规则必须配置 keywords 或 metric");
                }
                if (hasMetric && root.path("maxLines").asInt(0) <= 0) {
                    throw BizException.of(ErrorCodes.RUL_REGEX_INVALID, "度量阈值 maxLines 必须大于 0");
                }
            }
            default -> throw BizException.of(ErrorCodes.RUL_REGEX_INVALID,
                    "内置引擎不支持的检测模式：" + type);
        }
    }

    /** 校验正则 flags 仅包含 i/m/s/x/u。 */
    private static void validateFlags(String flags) {
        if (flags == null || flags.isBlank()) {
            return;
        }
        for (char c : flags.toCharArray()) {
            if ("imsxu".indexOf(c) < 0) {
                throw BizException.of(ErrorCodes.RUL_REGEX_INVALID, "不支持的正则标志：" + c);
            }
        }
    }
}
