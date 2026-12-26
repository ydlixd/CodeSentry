-- ============================================================
-- V9：规则校准（试点阶段误报治理）
--
-- 自扫描问题的误报分析发现系统性误报：
--   CS-JAVA-SQLI-002：${} 命中 Spring @Value 占位符与日志占位符
--   CS-ANY-HTTP-033：http:// 命中 XML 命名空间、本机地址与示例域名
-- 校准策略：收紧上下文约束，不降低真实缺陷的覆盖。
-- ============================================================

UPDATE rule_definition
   SET pattern_json = '{"type": "regex", "pattern": "(?i)(select|insert|update|delete)[^;]{0,200}\\$\\{[^}]+\\}"}'
 WHERE rule_id = 'CS-JAVA-SQLI-002';

UPDATE rule_definition
   SET pattern_json = '{"type": "regex", "pattern": "http://(?!localhost|127\\.0\\.0\\.1|0\\.0\\.0\\.0|www\\.w3\\.org|example\\.|schemas\\.)[a-zA-Z0-9][a-zA-Z0-9.\\-]*"}'
 WHERE rule_id = 'CS-ANY-HTTP-033';

-- TODO 类标记降为提示级，避免淹没中高危结论
UPDATE rule_definition SET severity = 'INFO' WHERE rule_id = 'CS-ANY-QUALITY-019';
