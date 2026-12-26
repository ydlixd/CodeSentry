-- ============================================================
-- V10：明文 HTTP 规则校准
--
-- 自扫描发现 CS-ANY-CRYPTO-016 命中 pom.xml 的 XML 命名空间
-- （http://maven.apache.org/POM/4.0.0 等）共 35 条，属系统性误报。
-- 校准：负向断言排除规范站点与命名空间域名，保留真实外网明文地址的检出。
-- ============================================================

UPDATE rule_definition
   SET pattern_json = '{"type": "regex", "pattern": "(?i)http://(?!localhost|127\\.0\\.0\\.1|0\\.0\\.0\\.0|www\\.w3\\.org|maven\\.apache\\.org|schemas\\.|xmlns|java\\.sun\\.com|jakarta\\.ee|(?:www\\.)?springframework\\.org|(?:www\\.)?opensource\\.org)", "flags": "i", "message": "检测到明文 HTTP 地址"}'
 WHERE rule_id = 'CS-ANY-CRYPTO-016';
