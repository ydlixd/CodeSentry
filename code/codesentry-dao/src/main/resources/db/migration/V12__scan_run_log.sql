-- ============================================================
-- V12：扫描执行明细日志
--   背景：执行日志接口此前直接返回空列表，详情页只能展示阶段摘要，
--   无法看到拉取/规则加载/引擎执行/归一化等具体过程。
--   本表记录逐条执行日志，供详情页与「下载日志」使用。
-- ============================================================

CREATE TABLE IF NOT EXISTS scan_run_log (
    id          bigint       NOT NULL COMMENT '雪花主键',
    run_id      bigint       NOT NULL COMMENT '执行记录 ID',
    seq_no      int          NOT NULL DEFAULT 0 COMMENT '同一执行内的顺序号',
    stage_code  varchar(32)  DEFAULT NULL COMMENT '阶段编码：PULL/PARSE/LANGUAGE/ENGINE/NORMALIZE/GATE/REPORT',
    level       varchar(8)   NOT NULL DEFAULT 'INFO' COMMENT '日志级别：INFO/WARN/ERROR/DEBUG',
    message     varchar(2000) NOT NULL COMMENT '日志内容',
    logged_at   datetime(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '记录时间',
    PRIMARY KEY (id),
    KEY idx_run_log_run (run_id, seq_no),
    KEY idx_run_log_time (run_id, logged_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='扫描执行明细日志';
