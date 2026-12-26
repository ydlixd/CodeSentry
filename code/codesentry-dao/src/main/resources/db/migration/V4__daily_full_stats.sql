-- ============================================================
-- V4：看板日聚合完整口径
--   补 total / false_positive / waived 三列，
--   口径：total = open + fixed + closed + falsePositive + waived，
--   其中 open 仅统计 OPEN + REOPENED（未闭环）。
-- ============================================================

ALTER TABLE rpt_project_daily
    ADD COLUMN total          INT NOT NULL DEFAULT 0 COMMENT '当日问题总数（含误报与豁免）' AFTER project_id,
    ADD COLUMN false_positive INT NOT NULL DEFAULT 0 COMMENT '当日处于误报状态的问题数' AFTER closed_cnt,
    ADD COLUMN waived         INT NOT NULL DEFAULT 0 COMMENT '当日处于豁免状态的问题数' AFTER false_positive;
