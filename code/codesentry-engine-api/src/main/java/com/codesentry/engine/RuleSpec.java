package com.codesentry.engine;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 规则规格：执行器从 rule_definition（结合规则集与参数覆盖）装配后传给引擎的只读规则视图。
 * <p>patternJson 保持库中原样，由引擎按 type 字段自行解析，避免引擎依赖 DAO 实体。</p>
 */
public final class RuleSpec {

    private final String ruleId;
    private final String name;
    private final String language;
    private final String category;
    private final String severity;
    private final String engineCode;
    private final String cweId;
    private final String description;
    private final String remediation;
    private final String patternJson;
    private final Map<String, String> params;

    private RuleSpec(Builder b) {
        this.ruleId = b.ruleId;
        this.name = b.name;
        this.language = b.language;
        this.category = b.category;
        this.severity = b.severity;
        this.engineCode = b.engineCode;
        this.cweId = b.cweId;
        this.description = b.description;
        this.remediation = b.remediation;
        this.patternJson = b.patternJson;
        this.params = b.params == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(b.params));
    }

    public static Builder builder() {
        return new Builder();
    }

    public String getRuleId() {
        return ruleId;
    }

    public String getName() {
        return name;
    }

    public String getLanguage() {
        return language;
    }

    public String getCategory() {
        return category;
    }

    public String getSeverity() {
        return severity;
    }

    public String getEngineCode() {
        return engineCode;
    }

    public String getCweId() {
        return cweId;
    }

    public String getDescription() {
        return description;
    }

    public String getRemediation() {
        return remediation;
    }

    public String getPatternJson() {
        return patternJson;
    }

    public Map<String, String> getParams() {
        return params;
    }

    /** 规则语言是否覆盖目标语言：空、ANY、OTHER 视为全语言规则。 */
    public boolean matchesLanguage(String targetLanguage) {
        if (language == null || language.isBlank()
                || "ANY".equalsIgnoreCase(language) || "OTHER".equalsIgnoreCase(language)
                || "*".equals(language)) {
            return true;
        }
        return targetLanguage != null && language.equalsIgnoreCase(targetLanguage);
    }

    /** 规则规格构建器，供内置规则目录与规则加载器复用。 */
    public static final class Builder {

        private String ruleId;
        private String name;
        private String language;
        private String category;
        private String severity;
        private String engineCode;
        private String cweId;
        private String description;
        private String remediation;
        private String patternJson;
        private Map<String, String> params;

        public Builder ruleId(String value) {
            this.ruleId = value;
            return this;
        }

        public Builder name(String value) {
            this.name = value;
            return this;
        }

        public Builder language(String value) {
            this.language = value;
            return this;
        }

        public Builder category(String value) {
            this.category = value;
            return this;
        }

        public Builder severity(String value) {
            this.severity = value;
            return this;
        }

        public Builder engineCode(String value) {
            this.engineCode = value;
            return this;
        }

        public Builder cweId(String value) {
            this.cweId = value;
            return this;
        }

        public Builder description(String value) {
            this.description = value;
            return this;
        }

        public Builder remediation(String value) {
            this.remediation = value;
            return this;
        }

        public Builder patternJson(String value) {
            this.patternJson = value;
            return this;
        }

        public Builder params(Map<String, String> value) {
            this.params = value;
            return this;
        }

        public RuleSpec build() {
            return new RuleSpec(this);
        }
    }
}
