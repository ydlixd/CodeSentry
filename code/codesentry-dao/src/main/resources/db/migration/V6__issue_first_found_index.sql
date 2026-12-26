-- ============================================================
-- V6：问题首次发现时间索引
--   /dashboard/daily 的 newCount 按 first_found_at 区间计数，
--   缺少索引时每次都是全表扫描（500k 行约 5s），并把连接池打满（I7 压测发现）。
--   MySQL 不支持 CREATE INDEX IF NOT EXISTS，动态 SQL 保证幂等。
-- ============================================================

SET @exists := (
    SELECT COUNT(*) FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'iss_issue' AND index_name = 'idx_issue_first_found'
);
SET @ddl := IF(@exists = 0,
    'CREATE INDEX idx_issue_first_found ON iss_issue (first_found_at)',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
