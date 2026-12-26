package com.codesentry.engine;

/**
 * 引擎命中结果：引擎只负责填充规则、定位、片段与说明，fingerprint 由扫描执行器统一计算。
 */
public class Finding {

    /** 规则 ID。 */
    private String ruleId;

    /** 规则名称快照。 */
    private String ruleName;

    /** 风险等级。 */
    private String severity;

    /** 检测维度。 */
    private String category;

    /** 语言。 */
    private String language;

    /** 仓库内相对路径。 */
    private String filePath;

    /** 起始行，从 1 开始。 */
    private int startLine;

    /** 结束行，从 1 开始。 */
    private int endLine;

    /** 命中代码片段，最多 2000 字。 */
    private String snippet;

    /** 命中说明。 */
    private String message;

    /** 修复建议。 */
    private String suggestion;

    /** 指纹：SHA-256(ruleId|相对路径|命中上下文)，由执行器统一计算。 */
    private String fingerprint;

    /** 上下文 SimHash64，由执行器统一计算，用于报表相似度统计。 */
    private Long contextSimhash;

    /** 污点数据流轨迹（JSON，来自 Semgrep dataflow traces） */
    private String dataflowJson;

    /** 数据流涉及符号（逗号分隔） */
    private String dataflowSymbols;

    public String getRuleId() {
        return ruleId;
    }

    public void setRuleId(String ruleId) {
        this.ruleId = ruleId;
    }

    public String getRuleName() {
        return ruleName;
    }

    public void setRuleName(String ruleName) {
        this.ruleName = ruleName;
    }

    public String getSeverity() {
        return severity;
    }

    public void setSeverity(String severity) {
        this.severity = severity;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    public String getFilePath() {
        return filePath;
    }

    public void setFilePath(String filePath) {
        this.filePath = filePath;
    }

    public int getStartLine() {
        return startLine;
    }

    public void setStartLine(int startLine) {
        this.startLine = startLine;
    }

    public int getEndLine() {
        return endLine;
    }

    public void setEndLine(int endLine) {
        this.endLine = endLine;
    }

    public String getSnippet() {
        return snippet;
    }

    public void setSnippet(String snippet) {
        this.snippet = snippet;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getSuggestion() {
        return suggestion;
    }

    public void setSuggestion(String suggestion) {
        this.suggestion = suggestion;
    }

    public String getFingerprint() {
        return fingerprint;
    }

    public void setFingerprint(String fingerprint) {
        this.fingerprint = fingerprint;
    }

    public Long getContextSimhash() {
        return contextSimhash;
    }

    public void setContextSimhash(Long contextSimhash) {
        this.contextSimhash = contextSimhash;
    }

    public String getDataflowJson() {
        return dataflowJson;
    }

    public void setDataflowJson(String dataflowJson) {
        this.dataflowJson = dataflowJson;
    }

    public String getDataflowSymbols() {
        return dataflowSymbols;
    }

    public void setDataflowSymbols(String dataflowSymbols) {
        this.dataflowSymbols = dataflowSymbols;
    }
}
