-- ============================================================
-- V11：低危规则精修（降低噪声，保留真实缺陷）
--
-- CS-JAVA-QUALITY-018：原正则只匹配 catch 头部，把「捕获后包装重抛」
--   这一规范写法也判为过宽捕获（自扫描 46 条中绝大多数属此类）。
--   改为 catch 后 300 字符内无 throw 才算命中，即真正被吞掉或仅记日志。
-- CS-ANY-STYLE-009：与 CS-ANY-QUALITY-019 重复，且关键字匹配把
--   TODO_STATUS、CS-XXX-nnnn 等标识符当成待办。改为只匹配注释开头的标记。
-- ============================================================

UPDATE rule_definition
   SET pattern_json = '{"type": "regex", "pattern": "catch\\s*\\(\\s*(Exception|Throwable)\\s+\\w+\\s*\\)\\s*\\{(?:(?!throw\\s)[\\s\\S]){0,300}?\\}"}'
 WHERE rule_id = 'CS-JAVA-QUALITY-018';

UPDATE rule_definition
   SET pattern_json = '{"type": "regex", "pattern": "(?m)^\\s*(?://|#|--|\\*)\\s*(TODO|FIXME|XXX)\\b"}'
 WHERE rule_id = 'CS-ANY-STYLE-009';
