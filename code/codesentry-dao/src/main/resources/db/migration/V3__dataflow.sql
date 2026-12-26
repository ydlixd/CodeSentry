-- ============================================================
-- V3：数据流（taint）支持
--   1) iss_issue 增加数据流轨迹字段
--   2) 新增 iss_dataflow_ref：记录问题数据流中的符号引用，供增量扫描反向扩散
-- ============================================================

ALTER TABLE iss_issue
    ADD COLUMN dataflow_json    LONGTEXT     NULL COMMENT '污点数据流轨迹（Semgrep dataflow traces，JSON）' AFTER code_snippet,
    ADD COLUMN dataflow_symbols VARCHAR(1024) NULL COMMENT '轨迹中的源/汇/传播符号（逗号分隔，最多 20 个）' AFTER dataflow_json;

CREATE TABLE iss_dataflow_ref (
    id          BIGINT        NOT NULL COMMENT '雪花主键',
    project_id  BIGINT        NOT NULL COMMENT '项目 ID',
    issue_id    BIGINT        NOT NULL COMMENT '问题 ID',
    run_id      BIGINT        NOT NULL COMMENT '首次发现该数据流的执行记录 ID',
    symbol      VARCHAR(128)  NOT NULL COMMENT '数据流符号：变量名、方法名或类名',
    file_path   VARCHAR(512)  NOT NULL COMMENT '符号所在文件（相对路径）',
    created_by  BIGINT        NULL COMMENT '创建人',
    created_at  DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（UTC）',
    updated_by  BIGINT        NULL COMMENT '最后修改人',
    updated_at  DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间（UTC）',
    deleted     TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 正常 1 删除',
    PRIMARY KEY (id),
    KEY idx_df_project_symbol (project_id, symbol),
    KEY idx_df_issue (issue_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='问题数据流符号引用，用于增量扫描的反向扩散';
