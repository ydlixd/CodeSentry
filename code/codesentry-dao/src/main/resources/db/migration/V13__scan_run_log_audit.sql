-- ============================================================
-- V13：scan_run_log 补齐审计列
--   ScanRunLog 继承 BaseEntity，需要 created_by/created_at/updated_by/updated_at/deleted，
--   V12 建表时遗漏，导致查询报 Unknown column 'created_by'。
-- ============================================================

SET @db := DATABASE();

SET @sql := (
    SELECT IF(COUNT(*) = 0,
              'ALTER TABLE scan_run_log ADD COLUMN created_by bigint DEFAULT NULL COMMENT ''创建人用户 ID''',
              'SELECT 1')
    FROM information_schema.columns
    WHERE table_schema = @db AND table_name = 'scan_run_log' AND column_name = 'created_by'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @sql := (
    SELECT IF(COUNT(*) = 0,
              'ALTER TABLE scan_run_log ADD COLUMN created_at datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT ''创建时间''',
              'SELECT 1')
    FROM information_schema.columns
    WHERE table_schema = @db AND table_name = 'scan_run_log' AND column_name = 'created_at'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @sql := (
    SELECT IF(COUNT(*) = 0,
              'ALTER TABLE scan_run_log ADD COLUMN updated_by bigint DEFAULT NULL COMMENT ''修改人用户 ID''',
              'SELECT 1')
    FROM information_schema.columns
    WHERE table_schema = @db AND table_name = 'scan_run_log' AND column_name = 'updated_by'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @sql := (
    SELECT IF(COUNT(*) = 0,
              'ALTER TABLE scan_run_log ADD COLUMN updated_at datetime(3) DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT ''修改时间''',
              'SELECT 1')
    FROM information_schema.columns
    WHERE table_schema = @db AND table_name = 'scan_run_log' AND column_name = 'updated_at'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @sql := (
    SELECT IF(COUNT(*) = 0,
              'ALTER TABLE scan_run_log ADD COLUMN deleted tinyint(1) NOT NULL DEFAULT 0 COMMENT ''逻辑删除标记，0 正常 1 删除''',
              'SELECT 1')
    FROM information_schema.columns
    WHERE table_schema = @db AND table_name = 'scan_run_log' AND column_name = 'deleted'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
