-- ============================================================
-- V5：看板存量统计索引
--   /dashboard/daily 在未指定项目时按 status 做全量分组，
--   idx_issue_status 让该分组走覆盖索引而不是全表扫描（I7 压测发现）。
--   MySQL 不支持 CREATE INDEX IF NOT EXISTS，用信息表判断 + 动态 SQL 保证幂等。
-- ============================================================

SET @exists := (
    SELECT COUNT(*) FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'iss_issue' AND index_name = 'idx_issue_status'
);
SET @ddl := IF(@exists = 0,
    'CREATE INDEX idx_issue_status ON iss_issue (status, deleted)',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
