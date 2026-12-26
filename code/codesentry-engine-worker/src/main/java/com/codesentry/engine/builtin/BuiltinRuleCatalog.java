package com.codesentry.engine.builtin;

import com.codesentry.common.util.JsonUtil;
import com.codesentry.engine.RuleSpec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 内置规则目录：定义内置正则引擎自带的 16 条规则，覆盖注入、命令执行、密钥泄露、弱哈希、
 * 反序列化、XSS、路径穿越、空 catch、控制台输出、未完成标记、超长方法与明文 HTTP 等场景。
 * <p>数据库 rule_definition 存在同 rule_id 记录时以库中定义为准，目录仅用于首次初始化与降级兜底。</p>
 */
public final class BuiltinRuleCatalog {

    private BuiltinRuleCatalog() {
    }

    /** 目录规则默认引擎编码。 */
    public static final String ENGINE_CODE = BuiltinRegexEngine.ENGINE_CODE;

    private static final List<RuleSpec> DEFAULTS = buildDefaults();

    /** 返回全部内置规则（不可变顺序列表）。 */
    public static List<RuleSpec> defaults() {
        return DEFAULTS;
    }

    /** 按规则 ID 查找内置规则，未命中返回 null。 */
    public static RuleSpec byRuleId(String ruleId) {
        if (ruleId == null) {
            return null;
        }
        return DEFAULTS.stream().filter(r -> ruleId.equals(r.getRuleId())).findFirst().orElse(null);
    }

    /** 构建规则目录，规则 ID 与 V2 初始化脚本保持一致，新增规则按序号续排。 */
    private static List<RuleSpec> buildDefaults() {
        List<RuleSpec> rules = new ArrayList<>();

        rules.add(RuleSpec.builder()
                .ruleId("CS-JAVA-SQLI-001")
                .name("SQL 语句拼接注入")
                .language("JAVA")
                .category("SECURITY")
                .severity("CRITICAL")
                .cweId("CWE-89")
                .engineCode(ENGINE_CODE)
                .description("将外部输入直接拼接进 SQL 语句，未使用预编译参数，存在注入风险")
                .remediation("改用 PreparedStatement 占位符传参，禁止字符串拼接构造 SQL")
                .patternJson(regex("(select|insert|update|delete).{0,120}(from|into|set).{0,120}[+]", "i", // codesentry:ignore CS-JAVA-SQLI-001 —— 规则样例：SQL 拼接模式的说明文本
                        "检测到 SQL 语句字符串拼接"))
                .build());

        rules.add(RuleSpec.builder()
                .ruleId("CS-JAVA-SECRET-002")
                .name("硬编码口令")
                .language("JAVA")
                .category("SECRET")
                .severity("CRITICAL")
                .cweId("CWE-798")
                .engineCode(ENGINE_CODE)
                .description("源码中以字面量形式写入口令，随代码库泄露即失效")
                .remediation("口令移至配置中心或环境变量，并按密钥管理规范轮换")
                .patternJson(assignmentKeyword(List.of("password", "passwd", "pwd"), 6, null,
                        "检测到硬编码口令"))
                .build());

        rules.add(RuleSpec.builder()
                .ruleId("CS-ANY-SECRET-003")
                .name("云访问密钥泄露")
                .language("OTHER")
                .category("SECRET")
                .severity("CRITICAL")
                .cweId("CWE-798")
                .engineCode(ENGINE_CODE)
                .description("源码中出现云平台访问密钥或私有令牌字面量")
                .remediation("立即吊销该密钥并重新签发，改用临时凭证或密钥托管服务")
                .patternJson(assignmentKeyword(List.of("access_key", "accessKey", "secret_key", "secretKey",
                        "private_token"), 16, null, "检测到云访问密钥字面量"))
                .build());

        rules.add(RuleSpec.builder()
                .ruleId("CS-JAVA-CMDI-004")
                .name("命令执行危险函数")
                .language("JAVA")
                .category("SECURITY")
                .severity("CRITICAL")
                .cweId("CWE-78")
                .engineCode(ENGINE_CODE)
                .description("调用 Runtime 执行外部命令，参数可控时形成命令注入")
                .remediation("改用白名单校验的安全封装，禁止拼接用户输入到命令行")
                .patternJson(keyword(List.of("getRuntime().exec(", "ProcessBuilder("), "contains", 0, // codesentry:ignore CS-JAVA-CMDI-004 —— 规则样例：命令执行模式的说明文本
                        null, false, "检测到命令执行调用"))
                .build());

        rules.add(RuleSpec.builder()
                .ruleId("CS-JAVA-DESER-005")
                .name("不安全反序列化")
                .language("JAVA")
                .category("SECURITY")
                .severity("HIGH")
                .cweId("CWE-502")
                .engineCode(ENGINE_CODE)
                .description("直接对不可信字节流执行 Java 反序列化，可被构造利用链")
                .remediation("引入反序列化白名单过滤，或改用 JSON 等安全序列化协议")
                .patternJson(keyword(List.of("new ObjectInputStream(", "readObject()"), "contains", 0, // codesentry:ignore CS-JAVA-DESER-005 CS-JAVA-DESER-009 —— 规则样例：反序列化模式的说明文本
                        null, false, "检测到反序列化调用"))
                .build());

        rules.add(RuleSpec.builder()
                .ruleId("CS-JAVA-CRYPTO-006")
                .name("弱哈希算法")
                .language("JAVA")
                .category("SECURITY")
                .severity("MEDIUM")
                .cweId("CWE-328")
                .engineCode(ENGINE_CODE)
                .description("使用 MD5 或 SHA-1 处理口令与敏感数据，抗碰撞强度不足") // codesentry:ignore CS-JAVA-CRYPTO-006 —— 规则样例：弱哈希模式的说明文本
                .remediation("口令使用 BCrypt(12)，摘要使用 SHA-256 及以上算法")
                .patternJson(keyword(List.of("MD5", "SHA-1", "SHA1"), "contains", 0, "MessageDigest", // codesentry:ignore CS-JAVA-CRYPTO-006 —— 规则样例：弱哈希整改建议文本
                        false, "检测到弱哈希算法"))
                .build());

        rules.add(RuleSpec.builder()
                .ruleId("CS-JAVA-QUALITY-007")
                .name("空 catch 块")
                .language("JAVA")
                .category("QUALITY")
                .severity("MEDIUM")
                .cweId("CWE-390")
                .engineCode(ENGINE_CODE)
                .description("捕获异常后不做任何处理，故障被静默吞掉，问题难以定位")
                .remediation("至少记录 WARN 级日志并保留上下文，或向上抛出受检异常")
                .patternJson(emptyBlock(List.of("catch"), "检测到空 catch 块"))
                .build());

        rules.add(RuleSpec.builder()
                .ruleId("CS-JAVA-STYLE-008")
                .name("控制台直接输出")
                .language("JAVA")
                .category("STYLE")
                .severity("LOW")
                .cweId("")
                .engineCode(ENGINE_CODE)
                .description("使用标准输出打印运行时信息，绕过日志框架与级别控制")
                .remediation("改用 SLF4J 记录日志，按级别与业务标识输出")
                .patternJson(keyword(List.of("System.out.print", "System.err.print"), "contains", 0, // codesentry:ignore CS-JAVA-STYLE-020 CS-JAVA-STYLE-008 —— 规则样例：System.out 规则的关键字定义
                        null, true, "检测到控制台直接输出"))
                .build());

        rules.add(RuleSpec.builder()
                .ruleId("CS-ANY-STYLE-009")
                .name("未完成标记")
                .language("OTHER")
                .category("STYLE")
                .severity("LOW")
                .cweId("")
                .engineCode(ENGINE_CODE)
                .description("源码中遗留 TODO 或 FIXME 标记，存在未完成逻辑")
                .remediation("补全实现或登记为待办事项，合入前清理标记")
                .patternJson(metricKeywords(List.of("TODO", "FIXME", "XXX"), true, "检测到未完成标记"))
                .build());

        rules.add(RuleSpec.builder()
                .ruleId("CS-JS-SQLI-010")
                .name("前端 SQL 字符串拼接")
                .language("JAVASCRIPT")
                .category("SECURITY")
                .severity("HIGH")
                .cweId("CWE-89")
                .engineCode(ENGINE_CODE)
                .description("前端脚本中拼接 SQL 片段，易随请求直接下发到后端执行")
                .remediation("禁止前端持有 SQL 语句，查询条件以参数对象提交后端")
                .patternJson(regex("(select|insert|update|delete).{0,120}[+]", "i",
                        "检测到前端 SQL 拼接"))
                .build());

        rules.add(RuleSpec.builder()
                .ruleId("CS-PY-SECRET-011")
                .name("Python 硬编码密钥")
                .language("PYTHON")
                .category("SECRET")
                .severity("HIGH")
                .cweId("CWE-798")
                .engineCode(ENGINE_CODE)
                .description("Python 脚本中以字面量写入密钥或令牌")
                .remediation("改用环境变量或密钥管理服务读取，代码库不保留明文")
                .patternJson(assignmentKeyword(List.of("api_key", "apikey", "secret", "token"), 8, null,
                        "检测到 Python 硬编码密钥"))
                .build());

        rules.add(RuleSpec.builder()
                .ruleId("CS-JAVA-DEPEND-012")
                .name("依赖清单高危组件")
                .language("JAVA")
                .category("DEPEND")
                .severity("HIGH")
                .cweId("CWE-1104")
                .engineCode("trivy")
                .description("构建清单引用的组件版本命中离线漏洞库中的高危条目")
                .remediation("升级到漏洞库建议的修复版本，并回归受影响功能")
                .patternJson(vulnMatch())
                .build());

        rules.add(RuleSpec.builder()
                .ruleId("CS-ANY-XSS-013")
                .name("输出未转义导致 XSS")
                .language("OTHER")
                .category("SECURITY")
                .severity("HIGH")
                .cweId("CWE-79")
                .engineCode(ENGINE_CODE)
                .description("将请求参数或用户输入直接写入响应与 DOM，未做 HTML 转义")
                .remediation("输出前统一 HTML 转义，前端使用文本绑定替代 innerHTML")
                .patternJson(regex("(?i)(innerHTML\\s*=|document\\.write\\(|getWriter\\(\\)\\s*\\.\\s*(print|write)\\(|"
                                + "out\\.print(ln)?\\()[^\\n;]{0,200}(getParameter\\(|getAttribute\\(|\\.value\\b|params?\\.)",
                        "i", "检测到输出未转义"))
                .build());

        rules.add(RuleSpec.builder()
                .ruleId("CS-JAVA-PATH-014")
                .name("路径穿越风险")
                .language("JAVA")
                .category("SECURITY")
                .severity("HIGH")
                .cweId("CWE-22")
                .engineCode(ENGINE_CODE)
                .description("使用包含 ../ 的相对路径构造文件路径，可能越出工作目录读取任意文件")
                .remediation("对路径做规范化并校验前缀，禁止直接拼接外部传入的相对路径")
                .patternJson(regex("(?i)(new\\s+(File|FileInputStream|FileOutputStream|FileReader)|"
                                + "Paths\\.get|Path\\.of|Files\\.\\w+)\\s*\\([^;\\n]{0,200}\\.\\.[/\\\\]",
                        "i", "检测到路径穿越写法"))
                .build());

        rules.add(RuleSpec.builder()
                .ruleId("CS-JAVA-METRIC-015")
                .name("超长方法")
                .language("JAVA")
                .category("QUALITY")
                .severity("LOW")
                .cweId("")
                .engineCode(ENGINE_CODE)
                .description("单个方法体行数超过阈值，可读性与可维护性下降")
                .remediation("按职责拆分方法，抽取私有方法与工具类")
                .params(Map.of("maxLines", "80"))
                .patternJson(longMethod(80, "检测到超长方法"))
                .build());

        rules.add(RuleSpec.builder()
                .ruleId("CS-ANY-CRYPTO-016")
                .name("明文 HTTP 传输")
                .language("OTHER")
                .category("SECURITY")
                .severity("MEDIUM")
                .cweId("CWE-319")
                .engineCode(ENGINE_CODE)
                .description("代码中出现明文 HTTP 地址，敏感数据可能以明文传输")
                .remediation("改用 HTTPS 地址，并在网关层强制跳转")
                .patternJson(regex("(?i)http://(?!localhost|127\\.0\\.0\\.1|0\\.0\\.0\\.0)", "i",
                        "检测到明文 HTTP 地址"))
                .build());

        // ---- 污点规则（taint）：由 Semgrep 以 mode: taint 执行，产出数据流轨迹 ----

        rules.add(RuleSpec.builder()
                .ruleId("CS-JAVA-TAINT-SQL-101")
                .name("污点传播：请求参数流入 SQL 执行")
                .language("JAVA")
                .category("SECURITY")
                .severity("CRITICAL")
                .cweId("CWE-89")
                .engineCode("semgrep")
                .description("外部输入经变量传播后进入 SQL 执行点，且未经过滤或参数化")
                .remediation("改用 PreparedStatement 占位符传参，或对输入做白名单校验")
                .patternJson(taint(
                        List.of("$REQ.getParameter(...)", "$REQ.getHeader(...)"),
                        List.of("$ST.executeQuery(...)", "$ST.executeUpdate(...)"), // codesentry:ignore CS-ANY-SQLI-003 —— 规则样例：taint 源与汇的 pattern 字符串
                        List.of("$PS.setString(...)", "$CONN.prepareStatement(...)"),
                        "检测到请求参数经变量传播进入 SQL 执行"))
                .build());

        rules.add(RuleSpec.builder()
                .ruleId("CS-JAVA-TAINT-CMD-102")
                .name("污点传播：请求参数流入命令执行")
                .language("JAVA")
                .category("SECURITY")
                .severity("CRITICAL")
                .cweId("CWE-78")
                .engineCode("semgrep")
                .description("外部输入经变量传播后进入 Runtime.exec 或 ProcessBuilder")
                .remediation("使用白名单映射固定命令，禁止把用户输入拼进命令行")
                .patternJson(taint(
                        List.of("$REQ.getParameter(...)", "$REQ.getHeader(...)"),
                        List.of("$RT.exec(...)", "new ProcessBuilder(...)"), // codesentry:ignore CS-JAVA-CMDI-004 —— 规则样例：taint 源 pattern 字符串
                        List.of("Pattern.matches(...)"),
                        "检测到请求参数经变量传播进入命令执行"))
                .build());

        rules.add(RuleSpec.builder()
                .ruleId("CS-JAVA-TAINT-XSS-103")
                .name("污点传播：请求参数直接写回响应")
                .language("JAVA")
                .category("SECURITY")
                .severity("HIGH")
                .cweId("CWE-79")
                .engineCode("semgrep")
                .description("外部输入未经转义直接写入 HTTP 响应，形成反射型 XSS")
                .remediation("输出前做 HTML 转义，或改用模板引擎的自动转义")
                .patternJson(taint(
                        List.of("$REQ.getParameter(...)", "$REQ.getHeader(...)"),
                        List.of("$RESP.getWriter().print(...)", "$RESP.getWriter().write(...)"), // codesentry:ignore CS-JAVA-XSS-011 —— 规则样例：XSS 汇 pattern 字符串
                        List.of("StringEscapeUtils.escapeHtml4(...)"),
                        "检测到请求参数未经转义写回响应"))
                .build());

        return List.copyOf(rules);
    }

    /** 构造 regex 模式 JSON。 */
    private static String regex(String pattern, String flags, String message) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("type", "regex");
        node.put("pattern", pattern);
        if (flags != null && !flags.isBlank()) {
            node.put("flags", flags);
        }
        node.put("message", message);
        return JsonUtil.toJson(node);
    }

    /** 构造污点模式 JSON：sources / sinks / sanitizers 均为正则，由 Semgrep 以 taint 模式执行。 */
    private static String taint(List<String> sources, List<String> sinks,
                                List<String> sanitizers, String message) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("type", "taint");
        node.put("sources", sources.stream().map(item -> Map.of("pattern", item)).toList());
        node.put("sinks", sinks.stream().map(item -> Map.of("pattern", item)).toList());
        if (sanitizers != null && !sanitizers.isEmpty()) {
            node.put("sanitizers", sanitizers.stream().map(item -> Map.of("pattern", item)).toList());
        }
        node.put("message", message);
        return JsonUtil.toJson(node);
    }

    /** 构造 keyword 模式 JSON，matchMode 支持 contains/assignment。 */
    private static String keyword(List<String> keywords, String matchMode, int minLength,
                                  String context, boolean caseSensitive, String message) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("type", "keyword");
        node.put("keywords", keywords);
        node.put("match", matchMode);
        if (minLength > 0) {
            node.put("minLength", minLength);
        }
        if (context != null && !context.isBlank()) {
            node.put("context", context);
        }
        if (caseSensitive) {
            node.put("caseSensitive", true);
        }
        node.put("message", message);
        return JsonUtil.toJson(node);
    }

    /** 构造赋值型关键字模式 JSON。 */
    private static String assignmentKeyword(List<String> keywords, int minLength, String context, String message) {
        return keyword(keywords, "assignment", minLength, context, false, message);
    }

    /** 构造空 catch 块模式 JSON。 */
    private static String emptyBlock(List<String> keywords, String message) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("type", "keyword");
        node.put("keywords", keywords);
        node.put("emptyBlock", true);
        node.put("message", message);
        return JsonUtil.toJson(node);
    }

    /** 构造关键字度量模式 JSON。 */
    private static String metricKeywords(List<String> keywords, boolean caseSensitive, String message) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("type", "metric");
        node.put("keywords", keywords);
        if (caseSensitive) {
            node.put("caseSensitive", true);
        }
        node.put("message", message);
        return JsonUtil.toJson(node);
    }

    /** 构造超长方法度量模式 JSON。 */
    private static String longMethod(int maxLines, String message) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("type", "metric");
        node.put("metric", "maxMethodLines");
        node.put("maxLines", maxLines);
        node.put("message", message);
        return JsonUtil.toJson(node);
    }

    /** 构造依赖漏洞匹配模式 JSON（由外部 SCA 引擎执行）。 */
    private static String vulnMatch() {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("type", "vulnMatch");
        node.put("severity", "HIGH");
        node.put("source", "offline-db");
        node.put("message", "依赖组件命中高危漏洞");
        return JsonUtil.toJson(node);
    }
}
