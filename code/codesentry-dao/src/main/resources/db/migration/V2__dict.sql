-- =====================================================================
-- 码巡 CodeSentry 静态数据初始化脚本（Flyway V2）
-- 依据《详细设计文档》3.6 初始化数据、《共享设计基线》第 6 节枚举字典、
--      《变更规格 V1.1》第 3 节新增表
-- 内容：角色 5 条、字典 82 条、内置规则包 1 条、内置规则 12 条、
--      默认规则集 1 条及启用项 12 条、默认门禁配置 1 条、通知渠道模板 6 条。
-- 约定：
--   1 种子行使用固定 id，配合 INSERT ... AS incoming ON DUPLICATE KEY UPDATE
--     实现幂等，重复执行只刷新可变列，不新增行；
--   2 不初始化用户与口令，管理员账号由启动初始化器（首次启动）创建；
--   3 主键为固定小整数，真实业务数据一律使用应用侧雪花 ID，两段区间不重叠。
-- =====================================================================
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- 1 角色（《详细设计文档》表 3-66，5 条）
-- ---------------------------------------------------------------------
INSERT INTO sys_role (id, role_code, name, data_scope, role_desc, permissions, builtin, status, sort_no, created_at, deleted)
VALUES
    (1001, 'SYS_ADMIN', '系统管理员', 'ALL', '平台全部功能与数据，负责组织、用户、参数与引擎维护', 'user:*,org:*,config:*,engine:*,audit:read', 1, 1, 1, CURRENT_TIMESTAMP(3), 0),
    (1002, 'RULE_ADMIN', '规则管理员', 'RULE_ALL', '规则与规则集全量维护，问题只读，可审批名单与豁免', 'rule:*,ruleset:*,exclusion:approve,issue:read', 1, 1, 2, CURRENT_TIMESTAMP(3), 0),
    (1003, 'PROJECT_OWNER', '项目负责人', 'PROJECT', '所属项目的配置、任务、门禁与问题指派', 'project:update,task:*,gate:config,issue:assign', 1, 1, 3, CURRENT_TIMESTAMP(3), 0),
    (1004, 'DEVELOPER', '研发人员', 'PROJECT', '所属项目的只读问题、标记修复、复测与豁免申请', 'issue:read,issue:mark_fixed,issue:retest,waiver:apply', 1, 1, 4, CURRENT_TIMESTAMP(3), 0),
    (1005, 'AUDITOR', '审计人员', 'READ_ALL', '全量只读，负责结果审计与报表导出', 'issue:read,report:*,audit:read,gate:read', 1, 1, 5, CURRENT_TIMESTAMP(3), 0)
AS incoming
ON DUPLICATE KEY UPDATE name = incoming.name,
    data_scope = incoming.data_scope,
    role_desc = incoming.role_desc,
    permissions = incoming.permissions,
    status = incoming.status,
    sort_no = incoming.sort_no;

-- ---------------------------------------------------------------------
-- 2 字典（《共享设计基线》6.2 枚举字典，按类型分组）
-- ---------------------------------------------------------------------
INSERT INTO sys_dict (id, dict_type, dict_code, dict_label, dict_value, sort_no, status, created_at, deleted)
VALUES
    (3001, 'severity', 'CRITICAL', '严重', 'CRITICAL', 1, 1, CURRENT_TIMESTAMP(3), 0),
    (3002, 'severity', 'HIGH', '高危', 'HIGH', 2, 1, CURRENT_TIMESTAMP(3), 0),
    (3003, 'severity', 'MEDIUM', '中危', 'MEDIUM', 3, 1, CURRENT_TIMESTAMP(3), 0),
    (3004, 'severity', 'LOW', '低危', 'LOW', 4, 1, CURRENT_TIMESTAMP(3), 0),
    (3005, 'severity', 'INFO', '提示', 'INFO', 5, 1, CURRENT_TIMESTAMP(3), 0),
    (3006, 'issue_status', 'OPEN', '待处理', 'OPEN', 1, 1, CURRENT_TIMESTAMP(3), 0),
    (3007, 'issue_status', 'FIXED', '已修复待复测', 'FIXED', 2, 1, CURRENT_TIMESTAMP(3), 0),
    (3008, 'issue_status', 'CLOSED', '已关闭', 'CLOSED', 3, 1, CURRENT_TIMESTAMP(3), 0),
    (3009, 'issue_status', 'REOPENED', '复测未通过', 'REOPENED', 4, 1, CURRENT_TIMESTAMP(3), 0),
    (3010, 'issue_status', 'FALSE_POSITIVE', '误报', 'FALSE_POSITIVE', 5, 1, CURRENT_TIMESTAMP(3), 0),
    (3011, 'issue_status', 'WAIVED', '已豁免', 'WAIVED', 6, 1, CURRENT_TIMESTAMP(3), 0),
    (3012, 'run_status', 'QUEUED', '排队', 'QUEUED', 1, 1, CURRENT_TIMESTAMP(3), 0),
    (3013, 'run_status', 'RUNNING', '执行中', 'RUNNING', 2, 1, CURRENT_TIMESTAMP(3), 0),
    (3014, 'run_status', 'SUCCESS', '成功', 'SUCCESS', 3, 1, CURRENT_TIMESTAMP(3), 0),
    (3015, 'run_status', 'FAILED', '失败', 'FAILED', 4, 1, CURRENT_TIMESTAMP(3), 0),
    (3016, 'run_status', 'TIMEOUT', '超时', 'TIMEOUT', 5, 1, CURRENT_TIMESTAMP(3), 0),
    (3017, 'run_status', 'CANCELED', '已取消', 'CANCELED', 6, 1, CURRENT_TIMESTAMP(3), 0),
    (3018, 'trigger_type', 'MANUAL', '手动', 'MANUAL', 1, 1, CURRENT_TIMESTAMP(3), 0),
    (3019, 'trigger_type', 'COMMIT', '提交', 'COMMIT', 2, 1, CURRENT_TIMESTAMP(3), 0),
    (3020, 'trigger_type', 'SCHEDULE', '定时', 'SCHEDULE', 3, 1, CURRENT_TIMESTAMP(3), 0),
    (3021, 'trigger_type', 'PIPELINE', '流水线', 'PIPELINE', 4, 1, CURRENT_TIMESTAMP(3), 0),
    (3022, 'scan_scope', 'INCREMENTAL', '增量', 'INCREMENTAL', 1, 1, CURRENT_TIMESTAMP(3), 0),
    (3023, 'scan_scope', 'FULL', '全量', 'FULL', 2, 1, CURRENT_TIMESTAMP(3), 0),
    (3024, 'gate_result', 'PASS', '通过', 'PASS', 1, 1, CURRENT_TIMESTAMP(3), 0),
    (3025, 'gate_result', 'BLOCK', '阻断', 'BLOCK', 2, 1, CURRENT_TIMESTAMP(3), 0),
    (3026, 'gate_result', 'WARN', '告警', 'WARN', 3, 1, CURRENT_TIMESTAMP(3), 0),
    (3027, 'gate_result', 'NOT_READY', '未完成', 'NOT_READY', 4, 1, CURRENT_TIMESTAMP(3), 0),
    (3028, 'category', 'STYLE', '编码规范', 'STYLE', 1, 1, CURRENT_TIMESTAMP(3), 0),
    (3029, 'category', 'QUALITY', '代码质量', 'QUALITY', 2, 1, CURRENT_TIMESTAMP(3), 0),
    (3030, 'category', 'SECURITY', '安全漏洞', 'SECURITY', 3, 1, CURRENT_TIMESTAMP(3), 0),
    (3031, 'category', 'DEPEND', '依赖风险', 'DEPEND', 4, 1, CURRENT_TIMESTAMP(3), 0),
    (3032, 'category', 'SECRET', '密钥泄露', 'SECRET', 5, 1, CURRENT_TIMESTAMP(3), 0),
    (3033, 'language', 'JAVA', 'Java', 'JAVA', 1, 1, CURRENT_TIMESTAMP(3), 0),
    (3034, 'language', 'JAVASCRIPT', 'JavaScript', 'JAVASCRIPT', 2, 1, CURRENT_TIMESTAMP(3), 0),
    (3035, 'language', 'TYPESCRIPT', 'TypeScript', 'TYPESCRIPT', 3, 1, CURRENT_TIMESTAMP(3), 0),
    (3036, 'language', 'PYTHON', 'Python', 'PYTHON', 4, 1, CURRENT_TIMESTAMP(3), 0),
    (3037, 'language', 'GO', 'Go', 'GO', 5, 1, CURRENT_TIMESTAMP(3), 0),
    (3038, 'language', 'CPP', 'C/C++', 'CPP', 6, 1, CURRENT_TIMESTAMP(3), 0),
    (3039, 'language', 'SQL', 'SQL', 'SQL', 7, 1, CURRENT_TIMESTAMP(3), 0),
    (3040, 'language', 'SHELL', 'Shell', 'SHELL', 8, 1, CURRENT_TIMESTAMP(3), 0),
    (3041, 'language', 'OTHER', '其他', 'OTHER', 9, 1, CURRENT_TIMESTAMP(3), 0),
    (3042, 'channel_type', 'INBOX', '站内信', 'INBOX', 1, 1, CURRENT_TIMESTAMP(3), 0),
    (3043, 'channel_type', 'EMAIL', '邮件', 'EMAIL', 2, 1, CURRENT_TIMESTAMP(3), 0),
    (3044, 'channel_type', 'WEBHOOK', '通用 Webhook', 'WEBHOOK', 3, 1, CURRENT_TIMESTAMP(3), 0),
    (3045, 'channel_type', 'DINGTALK', '钉钉', 'DINGTALK', 4, 1, CURRENT_TIMESTAMP(3), 0),
    (3046, 'channel_type', 'WECHAT_WORK', '企业微信', 'WECHAT_WORK', 5, 1, CURRENT_TIMESTAMP(3), 0),
    (3047, 'channel_type', 'FEISHU', '飞书', 'FEISHU', 6, 1, CURRENT_TIMESTAMP(3), 0),
    (3048, 'report_type', 'PATROL', '巡检报告', 'PATROL', 1, 1, CURRENT_TIMESTAMP(3), 0),
    (3049, 'report_type', 'QUALITY', '质量报表', 'QUALITY', 2, 1, CURRENT_TIMESTAMP(3), 0),
    (3050, 'report_type', 'AUDIT', '审计报表', 'AUDIT', 3, 1, CURRENT_TIMESTAMP(3), 0),
    (3051, 'report_format', 'PDF', 'PDF', 'PDF', 1, 1, CURRENT_TIMESTAMP(3), 0),
    (3052, 'report_format', 'EXCEL', 'Excel', 'EXCEL', 2, 1, CURRENT_TIMESTAMP(3), 0),
    (3053, 'report_format', 'WORD', 'Word', 'WORD', 3, 1, CURRENT_TIMESTAMP(3), 0),
    (3054, 'exclusion_type', 'WHITE', '白名单（抑制）', 'WHITE', 1, 1, CURRENT_TIMESTAMP(3), 0),
    (3055, 'exclusion_type', 'BLACK', '黑名单（保护）', 'BLACK', 2, 1, CURRENT_TIMESTAMP(3), 0),
    (3056, 'exclusion_scope', 'ISSUE', '单条问题', 'ISSUE', 1, 1, CURRENT_TIMESTAMP(3), 0),
    (3057, 'exclusion_scope', 'FINGERPRINT', '问题指纹', 'FINGERPRINT', 2, 1, CURRENT_TIMESTAMP(3), 0),
    (3058, 'exclusion_scope', 'FILE', '文件或目录', 'FILE', 3, 1, CURRENT_TIMESTAMP(3), 0),
    (3059, 'exclusion_scope', 'RULE', '规则', 'RULE', 4, 1, CURRENT_TIMESTAMP(3), 0),
    (3060, 'audit_action', 'ISSUE_CREATE', '创建', 'ISSUE_CREATE', 1, 1, CURRENT_TIMESTAMP(3), 0),
    (3061, 'audit_action', 'ASSIGN', '指派', 'ASSIGN', 2, 1, CURRENT_TIMESTAMP(3), 0),
    (3062, 'audit_action', 'FIX', '修复', 'FIX', 3, 1, CURRENT_TIMESTAMP(3), 0),
    (3063, 'audit_action', 'REOPEN', '重开', 'REOPEN', 4, 1, CURRENT_TIMESTAMP(3), 0),
    (3064, 'audit_action', 'CLOSE', '关闭', 'CLOSE', 5, 1, CURRENT_TIMESTAMP(3), 0),
    (3065, 'audit_action', 'FALSE_POSITIVE', '误报', 'FALSE_POSITIVE', 6, 1, CURRENT_TIMESTAMP(3), 0),
    (3066, 'audit_action', 'WAIVE', '豁免', 'WAIVE', 7, 1, CURRENT_TIMESTAMP(3), 0),
    (3067, 'audit_action', 'EXCLUSION_APPLY', '名单生效', 'EXCLUSION_APPLY', 8, 1, CURRENT_TIMESTAMP(3), 0),
    (3068, 'audit_action', 'EXCLUSION_REVOKE', '名单撤销', 'EXCLUSION_REVOKE', 9, 1, CURRENT_TIMESTAMP(3), 0),
    (3069, 'audit_action', 'EXPORT', '导出', 'EXPORT', 10, 1, CURRENT_TIMESTAMP(3), 0),
    (3070, 'theme_mode', 'LIGHT', '浅色', 'LIGHT', 1, 1, CURRENT_TIMESTAMP(3), 0),
    (3071, 'theme_mode', 'DARK', '深色', 'DARK', 2, 1, CURRENT_TIMESTAMP(3), 0),
    (3072, 'theme_mode', 'AUTO', '跟随系统', 'AUTO', 3, 1, CURRENT_TIMESTAMP(3), 0),
    (3073, 'theme_color', 'BLUE', '蓝色', 'BLUE', 1, 1, CURRENT_TIMESTAMP(3), 0),
    (3074, 'theme_color', 'CYAN', '青色', 'CYAN', 2, 1, CURRENT_TIMESTAMP(3), 0),
    (3075, 'theme_color', 'INDIGO', '靛蓝', 'INDIGO', 3, 1, CURRENT_TIMESTAMP(3), 0),
    (3076, 'theme_color', 'GREEN', '绿色', 'GREEN', 4, 1, CURRENT_TIMESTAMP(3), 0),
    (3077, 'theme_color', 'PURPLE', '紫色', 'PURPLE', 5, 1, CURRENT_TIMESTAMP(3), 0),
    (3078, 'theme_color', 'ORANGE', '橙色', 'ORANGE', 6, 1, CURRENT_TIMESTAMP(3), 0),
    (3079, 'data_scope', 'ALL', '全部', 'ALL', 1, 1, CURRENT_TIMESTAMP(3), 0),
    (3080, 'data_scope', 'RULE_ALL', '规则全量', 'RULE_ALL', 2, 1, CURRENT_TIMESTAMP(3), 0),
    (3081, 'data_scope', 'PROJECT', '所属项目', 'PROJECT', 3, 1, CURRENT_TIMESTAMP(3), 0),
    (3082, 'data_scope', 'READ_ALL', '全部只读', 'READ_ALL', 4, 1, CURRENT_TIMESTAMP(3), 0)
AS incoming
ON DUPLICATE KEY UPDATE dict_label = incoming.dict_label,
    dict_value = incoming.dict_value,
    sort_no = incoming.sort_no,
    status = incoming.status;

-- ---------------------------------------------------------------------
-- 3 默认门禁配置（《详细设计文档》表 3-68：严重/高危阻断、中危告警、
--   基线忽略、超时 300 秒、重复率 15%）
-- ---------------------------------------------------------------------
INSERT INTO gate_config (id, name, project_id, block_critical, block_high, enable_high_warn, warn_medium,
                         baseline_ignore, timeout_seconds, max_new_critical, max_new_high, duplicate_rate_limit,
                         is_default, created_at, deleted)
VALUES (2001, 'GATE-DEFAULT', NULL, 1, 1, 0, 1, 1, 300, 0, 0, 0.1500, 1, CURRENT_TIMESTAMP(3), 0)
AS incoming
ON DUPLICATE KEY UPDATE name = incoming.name,
    block_critical = incoming.block_critical,
    block_high = incoming.block_high,
    enable_high_warn = incoming.enable_high_warn,
    warn_medium = incoming.warn_medium,
    baseline_ignore = incoming.baseline_ignore,
    timeout_seconds = incoming.timeout_seconds,
    max_new_critical = incoming.max_new_critical,
    max_new_high = incoming.max_new_high,
    duplicate_rate_limit = incoming.duplicate_rate_limit,
    is_default = incoming.is_default;

-- ---------------------------------------------------------------------
-- 4 内置规则包与 12 条内置规则（对应 DET 内置正则规则引擎）
-- ---------------------------------------------------------------------
INSERT INTO rule_pack (id, pack_code, pack_name, pack_type, version, source, status, item_count,
                       published_at, remark, created_at, deleted)
VALUES (7001, 'PACK-BUILTIN', '内置基线规则包', 'BUILTIN', '1.0.0', 'BUILTIN', 'ACTIVE', 12,
        CURRENT_TIMESTAMP(3), '随产品发布的内置检测规则，覆盖注入、密钥、危险函数与规范类问题',
        CURRENT_TIMESTAMP(3), 0)
AS incoming
ON DUPLICATE KEY UPDATE pack_name = incoming.pack_name,
    pack_type = incoming.pack_type,
    version = incoming.version,
    status = incoming.status,
    item_count = incoming.item_count,
    remark = incoming.remark;

INSERT INTO rule_definition (id, rule_id, name, engine_code, language, category, severity, cwe_id,
                             description, remediation, pattern_json, param_schema, default_params,
                             pack_id, builtin, status, version, created_at, deleted)
VALUES
    (5001, 'CS-JAVA-SQLI-001', 'SQL 语句拼接注入', 'semgrep', 'JAVA', 'SECURITY', 'CRITICAL', 'CWE-89',
     '将外部输入直接拼接进 SQL 语句，未使用预编译参数，存在注入风险',
     '改用 PreparedStatement 占位符传参，禁止字符串拼接构造 SQL',
     '{"type":"regex","pattern":"(select|insert|update|delete).{0,120}(from|into|set).{0,120}[+]","flags":"i","message":"检测到 SQL 语句字符串拼接"}',
     '{"minLength":{"type":"integer","default":0}}', '{"minLength":0}',
     7001, 1, 1, 1, CURRENT_TIMESTAMP(3), 0),
    (5002, 'CS-JAVA-SECRET-002', '硬编码口令', 'semgrep', 'JAVA', 'SECRET', 'CRITICAL', 'CWE-798',
     '源码中以字面量形式写入口令，随代码库泄露即失效',
     '口令移至配置中心或环境变量，并按密钥管理规范轮换',
     '{"type":"keyword","keywords":["password","passwd","pwd"],"match":"assignment","minLength":6,"message":"检测到硬编码口令"}',
     '{"minLength":{"type":"integer","default":6}}', '{"minLength":6}',
     7001, 1, 1, 1, CURRENT_TIMESTAMP(3), 0),
    (5003, 'CS-ANY-SECRET-003', '云访问密钥泄露', 'semgrep', 'OTHER', 'SECRET', 'CRITICAL', 'CWE-798',
     '源码中出现云平台访问密钥或私有令牌字面量',
     '立即吊销该密钥并重新签发，改用临时凭证或密钥托管服务',
     '{"type":"keyword","keywords":["access_key","accessKey","secret_key","secretKey","private_token"],"match":"assignment","minLength":16,"message":"检测到云访问密钥字面量"}',
     '{"minLength":{"type":"integer","default":16}}', '{"minLength":16}',
     7001, 1, 1, 1, CURRENT_TIMESTAMP(3), 0),
    (5004, 'CS-JAVA-CMDI-004', '命令执行危险函数', 'semgrep', 'JAVA', 'SECURITY', 'CRITICAL', 'CWE-78',
     '调用 Runtime 执行外部命令，参数可控时形成命令注入',
     '改用白名单校验的安全封装，禁止拼接用户输入到命令行',
     '{"type":"keyword","keywords":["getRuntime().exec(","ProcessBuilder("],"message":"检测到命令执行调用"}',
     '{"allowList":{"type":"string","default":""}}', '{"allowList":""}',
     7001, 1, 1, 1, CURRENT_TIMESTAMP(3), 0),
    (5005, 'CS-JAVA-DESER-005', '不安全反序列化', 'semgrep', 'JAVA', 'SECURITY', 'HIGH', 'CWE-502',
     '直接对不可信字节流执行 Java 反序列化，可被构造利用链',
     '引入反序列化白名单过滤，或改用 JSON 等安全序列化协议',
     '{"type":"keyword","keywords":["new ObjectInputStream(","readObject()"],"message":"检测到反序列化调用"}',
     '{"allowClass":{"type":"string","default":""}}', '{"allowClass":""}',
     7001, 1, 1, 1, CURRENT_TIMESTAMP(3), 0),
    (5006, 'CS-JAVA-CRYPTO-006', '弱哈希算法', 'semgrep', 'JAVA', 'SECURITY', 'MEDIUM', 'CWE-328',
     '使用 MD5 或 SHA-1 处理口令与敏感数据，抗碰撞强度不足',
     '口令使用 BCrypt(12)，摘要使用 SHA-256 及以上算法',
     '{"type":"keyword","keywords":["MD5","SHA-1","SHA1"],"context":"MessageDigest","message":"检测到弱哈希算法"}',
     '{"minBits":{"type":"integer","default":256}}', '{"minBits":256}',
     7001, 1, 1, 1, CURRENT_TIMESTAMP(3), 0),
    (5007, 'CS-JAVA-QUALITY-007', '空 catch 块', 'semgrep', 'JAVA', 'QUALITY', 'MEDIUM', 'CWE-390',
     '捕获异常后不做任何处理，故障被静默吞掉，问题难以定位',
     '至少记录 WARN 级日志并保留上下文，或向上抛出受检异常',
     '{"type":"keyword","keywords":["catch"],"emptyBlock":true,"message":"检测到空 catch 块"}',
     '{"maxStatements":{"type":"integer","default":0}}', '{"maxStatements":0}',
     7001, 1, 1, 1, CURRENT_TIMESTAMP(3), 0),
    (5008, 'CS-JAVA-STYLE-008', '控制台直接输出', 'semgrep', 'JAVA', 'STYLE', 'LOW', '',
     '使用标准输出打印运行时信息，绕过日志框架与级别控制',
     '改用 SLF4J 记录日志，按级别与业务标识输出',
     '{"type":"keyword","keywords":["System.out.print","System.err.print"],"message":"检测到控制台直接输出"}',
     '{}', '{}',
     7001, 1, 1, 1, CURRENT_TIMESTAMP(3), 0),
    (5009, 'CS-ANY-STYLE-009', '未完成标记', 'metric', 'OTHER', 'STYLE', 'LOW', '',
     '源码中遗留 TODO 或 FIXME 标记，存在未完成逻辑',
     '补全实现或登记为待办事项，合入前清理标记',
     '{"type":"keyword","keywords":["TODO","FIXME","XXX"],"caseSensitive":true,"message":"检测到未完成标记"}',
     '{"excludeComments":{"type":"boolean","default":false}}', '{"excludeComments":false}',
     7001, 1, 1, 1, CURRENT_TIMESTAMP(3), 0),
    (5010, 'CS-JS-SQLI-010', '前端 SQL 字符串拼接', 'semgrep', 'JAVASCRIPT', 'SECURITY', 'HIGH', 'CWE-89',
     '前端脚本中拼接 SQL 片段，易随请求直接下发到后端执行',
     '禁止前端持有 SQL 语句，查询条件以参数对象提交后端',
     '{"type":"regex","pattern":"(select|insert|update|delete).{0,120}[+]","flags":"i","message":"检测到前端 SQL 拼接"}',
     '{"minLength":{"type":"integer","default":0}}', '{"minLength":0}',
     7001, 1, 1, 1, CURRENT_TIMESTAMP(3), 0),
    (5011, 'CS-PY-SECRET-011', 'Python 硬编码密钥', 'semgrep', 'PYTHON', 'SECRET', 'HIGH', 'CWE-798',
     'Python 脚本中以字面量写入密钥或令牌',
     '改用环境变量或密钥管理服务读取，代码库不保留明文',
     '{"type":"keyword","keywords":["api_key","apikey","secret","token"],"match":"assignment","minLength":8,"message":"检测到 Python 硬编码密钥"}',
     '{"minLength":{"type":"integer","default":8}}', '{"minLength":8}',
     7001, 1, 1, 1, CURRENT_TIMESTAMP(3), 0),
    (5012, 'CS-JAVA-DEPEND-012', '依赖清单高危组件', 'trivy', 'JAVA', 'DEPEND', 'HIGH', 'CWE-1104',
     '构建清单引用的组件版本命中离线漏洞库中的高危条目',
     '升级到漏洞库建议的修复版本，并回归受影响功能',
     '{"type":"vulnMatch","severity":"HIGH","source":"offline-db","message":"依赖组件命中高危漏洞"}',
     '{"minSeverity":{"type":"string","default":"HIGH"}}', '{"minSeverity":"HIGH"}',
     7001, 1, 1, 1, CURRENT_TIMESTAMP(3), 0)
AS incoming
ON DUPLICATE KEY UPDATE name = incoming.name,
    engine_code = incoming.engine_code,
    language = incoming.language,
    category = incoming.category,
    severity = incoming.severity,
    cwe_id = incoming.cwe_id,
    description = incoming.description,
    remediation = incoming.remediation,
    pattern_json = incoming.pattern_json,
    param_schema = incoming.param_schema,
    default_params = incoming.default_params,
    pack_id = incoming.pack_id,
    builtin = incoming.builtin,
    status = incoming.status;

INSERT INTO rule_pack_item (id, pack_id, rule_id, rule_name, language, category, severity, action,
                            payload_json, sort_no, created_at, deleted)
VALUES
    (7101, 7001, 'CS-JAVA-SQLI-001', 'SQL 语句拼接注入', 'JAVA', 'SECURITY', 'CRITICAL', 'UPSERT', '{"severity":"CRITICAL","engine":"semgrep"}', 1, CURRENT_TIMESTAMP(3), 0),
    (7102, 7001, 'CS-JAVA-SECRET-002', '硬编码口令', 'JAVA', 'SECRET', 'CRITICAL', 'UPSERT', '{"severity":"CRITICAL","engine":"semgrep"}', 2, CURRENT_TIMESTAMP(3), 0),
    (7103, 7001, 'CS-ANY-SECRET-003', '云访问密钥泄露', 'OTHER', 'SECRET', 'CRITICAL', 'UPSERT', '{"severity":"CRITICAL","engine":"semgrep"}', 3, CURRENT_TIMESTAMP(3), 0),
    (7104, 7001, 'CS-JAVA-CMDI-004', '命令执行危险函数', 'JAVA', 'SECURITY', 'CRITICAL', 'UPSERT', '{"severity":"CRITICAL","engine":"semgrep"}', 4, CURRENT_TIMESTAMP(3), 0),
    (7105, 7001, 'CS-JAVA-DESER-005', '不安全反序列化', 'JAVA', 'SECURITY', 'HIGH', 'UPSERT', '{"severity":"HIGH","engine":"semgrep"}', 5, CURRENT_TIMESTAMP(3), 0),
    (7106, 7001, 'CS-JAVA-CRYPTO-006', '弱哈希算法', 'JAVA', 'SECURITY', 'MEDIUM', 'UPSERT', '{"severity":"MEDIUM","engine":"semgrep"}', 6, CURRENT_TIMESTAMP(3), 0),
    (7107, 7001, 'CS-JAVA-QUALITY-007', '空 catch 块', 'JAVA', 'QUALITY', 'MEDIUM', 'UPSERT', '{"severity":"MEDIUM","engine":"semgrep"}', 7, CURRENT_TIMESTAMP(3), 0),
    (7108, 7001, 'CS-JAVA-STYLE-008', '控制台直接输出', 'JAVA', 'STYLE', 'LOW', 'UPSERT', '{"severity":"LOW","engine":"semgrep"}', 8, CURRENT_TIMESTAMP(3), 0),
    (7109, 7001, 'CS-ANY-STYLE-009', '未完成标记', 'OTHER', 'STYLE', 'LOW', 'UPSERT', '{"severity":"LOW","engine":"metric"}', 9, CURRENT_TIMESTAMP(3), 0),
    (7110, 7001, 'CS-JS-SQLI-010', '前端 SQL 字符串拼接', 'JAVASCRIPT', 'SECURITY', 'HIGH', 'UPSERT', '{"severity":"HIGH","engine":"semgrep"}', 10, CURRENT_TIMESTAMP(3), 0),
    (7111, 7001, 'CS-PY-SECRET-011', 'Python 硬编码密钥', 'PYTHON', 'SECRET', 'HIGH', 'UPSERT', '{"severity":"HIGH","engine":"semgrep"}', 11, CURRENT_TIMESTAMP(3), 0),
    (7112, 7001, 'CS-JAVA-DEPEND-012', '依赖清单高危组件', 'JAVA', 'DEPEND', 'HIGH', 'UPSERT', '{"severity":"HIGH","engine":"trivy"}', 12, CURRENT_TIMESTAMP(3), 0)
AS incoming
ON DUPLICATE KEY UPDATE rule_name = incoming.rule_name,
    language = incoming.language,
    category = incoming.category,
    severity = incoming.severity,
    action = incoming.action,
    payload_json = incoming.payload_json,
    sort_no = incoming.sort_no;

-- ---------------------------------------------------------------------
-- 5 默认规则集与启用项（RS-DEFAULT-ALL 启用内置 12 条规则）
-- ---------------------------------------------------------------------
INSERT INTO rule_set (id, name, code, org_id, scope, gate_config_id, is_default, version, status, created_at, deleted)
VALUES (4001, '默认规则集', 'RS-DEFAULT-ALL', NULL, 'GLOBAL', 2001, 1, 1, 1, CURRENT_TIMESTAMP(3), 0)
AS incoming
ON DUPLICATE KEY UPDATE name = incoming.name,
    scope = incoming.scope,
    gate_config_id = incoming.gate_config_id,
    is_default = incoming.is_default,
    status = incoming.status;

INSERT INTO rule_set_item (id, rule_set_id, rule_id, enabled, sort_no, created_at, deleted)
VALUES
    (4101, 4001, 'CS-JAVA-SQLI-001', 1, 1, CURRENT_TIMESTAMP(3), 0),
    (4102, 4001, 'CS-JAVA-SECRET-002', 1, 2, CURRENT_TIMESTAMP(3), 0),
    (4103, 4001, 'CS-ANY-SECRET-003', 1, 3, CURRENT_TIMESTAMP(3), 0),
    (4104, 4001, 'CS-JAVA-CMDI-004', 1, 4, CURRENT_TIMESTAMP(3), 0),
    (4105, 4001, 'CS-JAVA-DESER-005', 1, 5, CURRENT_TIMESTAMP(3), 0),
    (4106, 4001, 'CS-JAVA-CRYPTO-006', 1, 6, CURRENT_TIMESTAMP(3), 0),
    (4107, 4001, 'CS-JAVA-QUALITY-007', 1, 7, CURRENT_TIMESTAMP(3), 0),
    (4108, 4001, 'CS-JAVA-STYLE-008', 1, 8, CURRENT_TIMESTAMP(3), 0),
    (4109, 4001, 'CS-ANY-STYLE-009', 1, 9, CURRENT_TIMESTAMP(3), 0),
    (4110, 4001, 'CS-JS-SQLI-010', 1, 10, CURRENT_TIMESTAMP(3), 0),
    (4111, 4001, 'CS-PY-SECRET-011', 1, 11, CURRENT_TIMESTAMP(3), 0),
    (4112, 4001, 'CS-JAVA-DEPEND-012', 1, 12, CURRENT_TIMESTAMP(3), 0)
AS incoming
ON DUPLICATE KEY UPDATE enabled = incoming.enabled,
    sort_no = incoming.sort_no;

-- ---------------------------------------------------------------------
-- 6 通知渠道模板（站内信为默认渠道，其余为可选通道模板）
-- ---------------------------------------------------------------------
INSERT INTO ntf_channel (id, channel_code, channel_name, channel_type, project_id, config_json, template_json,
                         is_default, status, remark, created_at, deleted)
VALUES
    (6001, 'NTF-INBOX', '站内信', 'INBOX', NULL, NULL,
     '{"subject":"${title}","body":"${content}","link":"${link}"}', 1, 1,
     '默认渠道，全部项目可用，不依赖外部服务', CURRENT_TIMESTAMP(3), 0),
    (6002, 'NTF-EMAIL', '邮件通知', 'EMAIL', NULL,
     '{"smtpHost":"","smtpPort":465,"sslEnabled":true,"fromAddress":"","username":"","passwordCipher":""}',
     '{"subject":"[码巡] ${title}","body":"${content}","contentType":"HTML"}', 1, 1,
     'SMTP 通道模板，配置项在系统参数中维护，密码字段 AES-256-GCM 加密', CURRENT_TIMESTAMP(3), 0),
    (6003, 'NTF-WEBHOOK', '通用 Webhook', 'WEBHOOK', NULL,
     '{"url":"","method":"POST","secretCipher":"","timeoutMs":5000}',
     '{"subject":"[码巡] ${title}","body":"${content}","format":"json","signHeader":"X-CS-Signature"}', 1, 1,
     '通用 Webhook 通道模板，请求体可自定义，支持 HMAC 签名', CURRENT_TIMESTAMP(3), 0),
    (6004, 'NTF-DINGTALK', '钉钉机器人', 'DINGTALK', NULL,
     '{"webhook":"","secretCipher":"","atMobiles":[]}',
     '{"subject":"[码巡] ${title}","body":"${content}","format":"markdown"}', 1, 1,
     '钉钉群机器人模板，支持加签校验', CURRENT_TIMESTAMP(3), 0),
    (6005, 'NTF-WECHAT-WORK', '企业微信群机器人', 'WECHAT_WORK', NULL,
     '{"webhook":"","mentionedList":[]}',
     '{"subject":"[码巡] ${title}","body":"${content}","format":"markdown"}', 1, 1,
     '企业微信群机器人模板', CURRENT_TIMESTAMP(3), 0),
    (6006, 'NTF-FEISHU', '飞书机器人', 'FEISHU', NULL,
     '{"webhook":"","secretCipher":""}',
     '{"subject":"[码巡] ${title}","body":"${content}","format":"text"}', 1, 1,
     '飞书群机器人模板，支持签名校验', CURRENT_TIMESTAMP(3), 0)
AS incoming
ON DUPLICATE KEY UPDATE channel_name = incoming.channel_name,
    channel_type = incoming.channel_type,
    config_json = incoming.config_json,
    template_json = incoming.template_json,
    is_default = incoming.is_default,
    status = incoming.status,
    remark = incoming.remark;
