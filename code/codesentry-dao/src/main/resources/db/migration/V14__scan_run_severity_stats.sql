-- ============================================================
-- V14：scan_run 增加按等级的问题数快照
--   背景：问题只记录首发与最近一次执行，中间的执行无法反查当时的等级分布。
--   扫描结束时把本次各级数量写入执行记录，列表与详情直接用快照，
--   历史执行因未采集快照保持 0（前端显示「—」）。
-- ============================================================

SET @db := DATABASE();

SET @sql := (
    SELECT IF(COUNT(*) = 0,
              'ALTER TABLE scan_run ADD COLUMN critical_cnt int NOT NULL DEFAULT 0 COMMENT ''本次执行严重级问题数''',
              'SELECT 1')
    FROM information_schema.columns
    WHERE table_schema = @db AND table_name = 'scan_run' AND column_name = 'critical_cnt'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql := (
    SELECT IF(COUNT(*) = 0,
              'ALTER TABLE scan_run ADD COLUMN high_cnt int NOT NULL DEFAULT 0 COMMENT ''本次执行高危级问题数''',
              'SELECT 1')
    FROM information_schema.columns
    WHERE table_schema = @db AND table_name = 'scan_run' AND column_name = 'high_cnt'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql := (
    SELECT IF(COUNT(*) = 0,
              'ALTER TABLE scan_run ADD COLUMN medium_cnt int NOT NULL DEFAULT 0 COMMENT ''本次执行中危级问题数''',
              'SELECT 1')
    FROM information_schema.columns
    WHERE table_schema = @db AND table_name = 'scan_run' AND column_name = 'medium_cnt'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql := (
    SELECT IF(COUNT(*) = 0,
              'ALTER TABLE scan_run ADD COLUMN low_cnt int NOT NULL DEFAULT 0 COMMENT ''本次执行低危级问题数''',
              'SELECT 1')
    FROM information_schema.columns
    WHERE table_schema = @db AND table_name = 'scan_run' AND column_name = 'low_cnt'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql := (
    SELECT IF(COUNT(*) = 0,
              'ALTER TABLE scan_run ADD COLUMN info_cnt int NOT NULL DEFAULT 0 COMMENT ''本次执行提示级问题数''',
              'SELECT 1')
    FROM information_schema.columns
    WHERE table_schema = @db AND table_name = 'scan_run' AND column_name = 'info_cnt'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
