-- ============================================================
-- V7：问题列表分页索引
--   列表默认"按项目过滤 + 按 last_found_at 倒序 + 分页"，此前只能走 idx_issue_path
--   再 filesort（10 万行项目实测 16s，I7 压测发现）。
--   新增 (project_id, last_found_at) 复合索引，让排序与范围扫描同走一个索引。
--   MySQL 不支持 CREATE INDEX IF NOT EXISTS，动态 SQL 保证幂等。
-- ============================================================

SET @exists := (
    SELECT COUNT(*) FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'iss_issue'
      AND index_name = 'idx_issue_project_found'
);
SET @ddl := IF(@exists = 0,
    'CREATE INDEX idx_issue_project_found ON iss_issue (project_id, last_found_at)',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
