-- =====================================================================
-- 码巡 CodeSentry 数据库结构初始化脚本（Flyway V1）
-- 依据《码巡CodeSentry代码审查系统详细设计文档》第 3 章、
--      《三份文档共享设计基线》第 8 节、《变更规格 V1.1》第 3 节
-- 规范：
--   1 存储引擎 InnoDB，字符集 utf8mb4，排序规则 utf8mb4_0900_ai_ci；
--   2 主键 id BIGINT 由应用侧雪花算法生成，不使用 AUTO_INCREMENT；
--   3 每张表含 created_by / created_at / updated_by / updated_at / deleted；
--   4 时间统一 DATETIME(3)，created_at 默认 CURRENT_TIMESTAMP(3)，
--     updated_at 追加 ON UPDATE CURRENT_TIMESTAMP(3)，禁止 TIMESTAMP；
--   5 唯一索引命名 uk_*，普通索引命名 idx_*，唯一索引包含 deleted；
--   6 8 张分区表按 RANGE COLUMNS 月分区（2026-01 至 2027-12 共 24 个分区），
--     iss_issue 叠加 SUBPARTITION BY HASH(id) SUBPARTITIONS 16，
--     分区表主键与唯一索引均包含分区键；
--   7 不建物理外键，引用完整性由服务层保证。
-- 说明：本脚本由 Flyway 在空库执行一次，请勿手工重复执行。
-- =====================================================================
SET NAMES utf8mb4;

-- 本库不建物理外键，关闭外键检查以便迁移期按任意顺序建表
SET FOREIGN_KEY_CHECKS = 0;

-- ---------------------------------------------------------------------
-- 表 1/55  sys_user  用户（不分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE sys_user (
    id             BIGINT       NOT NULL COMMENT '雪花主键',
    username       VARCHAR(64)  NOT NULL COMMENT '登录名，唯一，允许字母数字点线',
    display_name   VARCHAR(64)  NOT NULL COMMENT '显示名，用于指派与报表',
    password_hash  VARCHAR(100) NULL COMMENT 'BCrypt 哈希，外部身份源账号为空',
    email          VARCHAR(128) NULL COMMENT '邮箱，通知使用，脱敏返回',
    phone          VARCHAR(32)  NULL COMMENT '手机号，脱敏返回',
    org_id         BIGINT       NULL COMMENT '所属组织，引用 sys_org',
    source         VARCHAR(16)  NOT NULL DEFAULT 'LOCAL' COMMENT '账号来源 LOCAL/LDAP/OIDC',
    status         SMALLINT     NOT NULL DEFAULT 1 COMMENT '1 启用 0 停用 2 锁定',
    fail_count     SMALLINT     NOT NULL DEFAULT 0 COMMENT '连续登录失败次数，达到 5 锁定',
    locked_until   DATETIME(3)  NULL COMMENT '锁定截止时间',
    pwd_updated_at DATETIME(3)  NULL COMMENT '口令更新时间，用于 90 天过期策略',
    last_login_at  DATETIME(3)  NULL COMMENT '最近登录时间',
    timezone       VARCHAR(64)  NOT NULL DEFAULT 'Asia/Shanghai' COMMENT '展示时区',
    locale         VARCHAR(16)  NOT NULL DEFAULT 'zh_CN' COMMENT '界面语言',
    remark         VARCHAR(256) NULL COMMENT '备注',
    created_by     BIGINT       NULL COMMENT '创建人用户 ID',
    created_at     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by     BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at     DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted        TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_user_username (username, deleted),
    KEY idx_sys_user_org (org_id, status),
    KEY idx_sys_user_email (email)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户表';

-- ---------------------------------------------------------------------
-- 表 2/55  sys_role  角色（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE sys_role (
    id          BIGINT       NOT NULL COMMENT '雪花主键',
    role_code   VARCHAR(32)  NOT NULL COMMENT '角色码 SYS_ADMIN/RULE_ADMIN/PROJECT_OWNER/DEVELOPER/AUDITOR',
    name        VARCHAR(64)  NOT NULL COMMENT '角色中文名',
    data_scope  VARCHAR(16)  NOT NULL DEFAULT 'PROJECT' COMMENT '数据范围 ALL/RULE_ALL/PROJECT/READ_ALL',
    role_desc   VARCHAR(256) NULL COMMENT '角色说明，用于权限配置界面',
    permissions TEXT         NULL COMMENT '权限点集合，逗号分隔，如 user:*,org:*',
    builtin     TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '1 内置角色不可删除 0 自定义',
    status      SMALLINT     NOT NULL DEFAULT 1 COMMENT '1 启用 0 停用',
    sort_no     INTEGER      NOT NULL DEFAULT 0 COMMENT '排序号，界面按升序展示',
    created_by  BIGINT       NULL COMMENT '创建人用户 ID',
    created_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by  BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at  DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted     TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_role_code (role_code, deleted),
    KEY idx_sys_role_status (status, sort_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色表';

-- ---------------------------------------------------------------------
-- 表 3/55  sys_user_role  用户角色关联（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE sys_user_role (
    id         BIGINT      NOT NULL COMMENT '雪花主键',
    user_id    BIGINT      NOT NULL COMMENT '用户 ID',
    role_id    BIGINT      NOT NULL COMMENT '角色 ID',
    role_code  VARCHAR(32) NOT NULL COMMENT '角色码冗余列，免关联查询',
    granted_by BIGINT      NULL COMMENT '授权人用户 ID',
    granted_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '授权时间',
    created_by BIGINT      NULL COMMENT '创建人用户 ID',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by BIGINT      NULL COMMENT '最后修改人用户 ID',
    updated_at DATETIME(3) NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted    TINYINT(1)  NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_role (user_id, role_id, deleted),
    KEY idx_user_role_role (role_id, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户角色关联表';

-- ---------------------------------------------------------------------
-- 表 4/55  sys_org  组织（树形）（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE sys_org (
    id         BIGINT       NOT NULL COMMENT '雪花主键',
    parent_id  BIGINT       NOT NULL DEFAULT 0 COMMENT '父组织 ID，0 为根节点',
    org_code   VARCHAR(64)  NOT NULL COMMENT '组织编码，全局唯一',
    name       VARCHAR(128) NOT NULL COMMENT '组织名称',
    org_path   VARCHAR(512) NOT NULL DEFAULT '/' COMMENT '物化路径，如 /1/11/，用于子树检索',
    org_level  SMALLINT     NOT NULL DEFAULT 1 COMMENT '层级，根为 1',
    leader_id  BIGINT       NULL COMMENT '负责人用户 ID',
    sort_no    INTEGER      NOT NULL DEFAULT 0 COMMENT '同级排序号',
    status     SMALLINT     NOT NULL DEFAULT 1 COMMENT '1 启用 0 停用',
    remark     VARCHAR(256) NULL COMMENT '备注',
    created_by BIGINT       NULL COMMENT '创建人用户 ID',
    created_at DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted    TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_org_code (org_code, deleted),
    KEY idx_org_parent (parent_id, status),
    KEY idx_org_path (org_path(191))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='组织表';

-- ---------------------------------------------------------------------
-- 表 5/55  sys_project  项目（不分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE sys_project (
    id              BIGINT       NOT NULL COMMENT '雪花主键',
    project_key     VARCHAR(32)  NOT NULL COMMENT '项目标识，小写字母数字中划线',
    name            VARCHAR(64)  NOT NULL COMMENT '项目名称',
    description     VARCHAR(512) NULL COMMENT '项目描述',
    org_id          BIGINT       NOT NULL COMMENT '所属组织',
    owner_id        BIGINT       NOT NULL COMMENT '项目负责人',
    rule_set_id     BIGINT       NULL COMMENT '绑定的规则集，空则继承全局默认',
    gate_config_id  BIGINT       NULL COMMENT '绑定的门禁配置',
    language_scope  VARCHAR(128) NULL COMMENT '语言范围，逗号分隔，空为全部',
    status          SMALLINT     NOT NULL DEFAULT 1 COMMENT '1 启用 0 归档',
    baseline_run_id BIGINT       NULL COMMENT '基线执行记录 ID',
    version         INTEGER      NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    created_by      BIGINT       NULL COMMENT '创建人用户 ID',
    created_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by      BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at      DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted         TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_project_key (project_key, deleted),
    KEY idx_sys_project_owner (owner_id, status),
    KEY idx_sys_project_org (org_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='项目表';

-- ---------------------------------------------------------------------
-- 表 6/55  sys_project_member  项目成员（不分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE sys_project_member (
    id         BIGINT      NOT NULL COMMENT '雪花主键',
    project_id BIGINT      NOT NULL COMMENT '项目 ID',
    user_id    BIGINT      NOT NULL COMMENT '用户 ID',
    role_code  VARCHAR(32) NOT NULL COMMENT '项目内角色，取值见角色字典',
    data_scope VARCHAR(16) NOT NULL DEFAULT 'PROJECT' COMMENT '数据范围 PROJECT/ALL/READONLY',
    joined_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '加入时间',
    created_by BIGINT      NULL COMMENT '创建人用户 ID',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by BIGINT      NULL COMMENT '最后修改人用户 ID',
    updated_at DATETIME(3) NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted    TINYINT(1)  NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_member_project_user (project_id, user_id, deleted),
    KEY idx_member_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='项目成员表';

-- ---------------------------------------------------------------------
-- 表 7/55  sys_config  系统参数（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE sys_config (
    id           BIGINT       NOT NULL COMMENT '雪花主键',
    config_key   VARCHAR(128) NOT NULL COMMENT '参数键，点分小写，如 audit.anchor.202603',
    config_value TEXT         NULL COMMENT '参数值，结构化值以 JSON 文本存储',
    value_type   VARCHAR(16)  NOT NULL DEFAULT 'STRING' COMMENT '值类型 STRING/NUMBER/BOOLEAN/JSON',
    config_group VARCHAR(32)  NOT NULL DEFAULT 'COMMON' COMMENT '分组 SCAN/ENGINE/AUDIT/REPORT/NOTIFY/COMMON',
    description  VARCHAR(512) NULL COMMENT '参数说明，界面展示',
    builtin      TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '1 内置参数不可删除',
    editable     TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '1 允许界面修改 0 只读',
    created_by   BIGINT       NULL COMMENT '创建人用户 ID',
    created_at   DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by   BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at   DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted      TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_config_key (config_key, deleted),
    KEY idx_config_group (config_group)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='系统参数表';

-- ---------------------------------------------------------------------
-- 表 8/55  sys_dict  字典（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE sys_dict (
    id         BIGINT       NOT NULL COMMENT '雪花主键',
    dict_type  VARCHAR(64)  NOT NULL COMMENT '字典类型，与枚举名一致，如 severity',
    dict_code  VARCHAR(64)  NOT NULL COMMENT '字典码，与枚举名一致，如 CRITICAL',
    dict_label VARCHAR(128) NOT NULL COMMENT '字典标签，界面展示中文',
    dict_value VARCHAR(128) NOT NULL COMMENT '字典值，入库取值，与 dict_code 一致',
    sort_no    INTEGER      NOT NULL DEFAULT 0 COMMENT '同类型内排序号',
    status     SMALLINT     NOT NULL DEFAULT 1 COMMENT '1 启用 0 停用',
    remark     VARCHAR(256) NULL COMMENT '备注',
    created_by BIGINT       NULL COMMENT '创建人用户 ID',
    created_at DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted    TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_dict_type_code (dict_type, dict_code, deleted),
    KEY idx_dict_type (dict_type, sort_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='字典表';

-- ---------------------------------------------------------------------
-- 表 9/55  sys_audit_log  审计日志（RANGE COLUMNS 月分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE sys_audit_log (
    id          BIGINT       NOT NULL COMMENT '雪花主键',
    trace_id    VARCHAR(64)  NOT NULL COMMENT '请求链路 ID',
    user_id     BIGINT       NULL COMMENT '操作人 ID，系统任务为空',
    username    VARCHAR(64)  NULL COMMENT '操作人登录名快照',
    module      VARCHAR(32)  NOT NULL COMMENT '域编码 IAM/ACC/SCH/ISS/RUL/RPT/OPS/OFF/ONL',
    action      VARCHAR(64)  NOT NULL COMMENT '动作编码，如 PROJECT_DELETE',
    object_type VARCHAR(32)  NULL COMMENT '对象类型',
    object_id   VARCHAR(64)  NULL COMMENT '对象 ID',
    before_json JSON         NULL COMMENT '变更前快照（脱敏后）',
    after_json  JSON         NULL COMMENT '变更后快照（脱敏后）',
    client_ip   VARCHAR(64)  NULL COMMENT '客户端 IP',
    user_agent  VARCHAR(256) NULL COMMENT '客户端 UA',
    result      VARCHAR(16)  NOT NULL DEFAULT 'SUCCESS' COMMENT 'SUCCESS/DENIED/FAILED',
    prev_hash   VARCHAR(64)  NULL COMMENT '前一条记录哈希',
    curr_hash   VARCHAR(64)  NOT NULL COMMENT '本条哈希 SHA-256(prev_hash+内容)',
    created_by  BIGINT       NULL COMMENT '创建人用户 ID',
    created_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by  BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at  DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted     TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id, created_at),
    KEY idx_audit_user_time (user_id, created_at),
    KEY idx_audit_module (module, action, created_at),
    KEY idx_audit_object (object_type, object_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='审计日志表'
PARTITION BY RANGE COLUMNS(created_at) (
    PARTITION p202601 VALUES LESS THAN ('2026-02-01 00:00:00'),
    PARTITION p202602 VALUES LESS THAN ('2026-03-01 00:00:00'),
    PARTITION p202603 VALUES LESS THAN ('2026-04-01 00:00:00'),
    PARTITION p202604 VALUES LESS THAN ('2026-05-01 00:00:00'),
    PARTITION p202605 VALUES LESS THAN ('2026-06-01 00:00:00'),
    PARTITION p202606 VALUES LESS THAN ('2026-07-01 00:00:00'),
    PARTITION p202607 VALUES LESS THAN ('2026-08-01 00:00:00'),
    PARTITION p202608 VALUES LESS THAN ('2026-09-01 00:00:00'),
    PARTITION p202609 VALUES LESS THAN ('2026-10-01 00:00:00'),
    PARTITION p202610 VALUES LESS THAN ('2026-11-01 00:00:00'),
    PARTITION p202611 VALUES LESS THAN ('2026-12-01 00:00:00'),
    PARTITION p202612 VALUES LESS THAN ('2027-01-01 00:00:00'),
    PARTITION p202701 VALUES LESS THAN ('2027-02-01 00:00:00'),
    PARTITION p202702 VALUES LESS THAN ('2027-03-01 00:00:00'),
    PARTITION p202703 VALUES LESS THAN ('2027-04-01 00:00:00'),
    PARTITION p202704 VALUES LESS THAN ('2027-05-01 00:00:00'),
    PARTITION p202705 VALUES LESS THAN ('2027-06-01 00:00:00'),
    PARTITION p202706 VALUES LESS THAN ('2027-07-01 00:00:00'),
    PARTITION p202707 VALUES LESS THAN ('2027-08-01 00:00:00'),
    PARTITION p202708 VALUES LESS THAN ('2027-09-01 00:00:00'),
    PARTITION p202709 VALUES LESS THAN ('2027-10-01 00:00:00'),
    PARTITION p202710 VALUES LESS THAN ('2027-11-01 00:00:00'),
    PARTITION p202711 VALUES LESS THAN ('2027-12-01 00:00:00'),
    PARTITION p202712 VALUES LESS THAN ('2028-01-01 00:00:00')
);

-- ---------------------------------------------------------------------
-- 表 10/55  repo_repository  代码仓库（不分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE repo_repository (
    id              BIGINT       NOT NULL COMMENT '雪花主键',
    project_id      BIGINT       NOT NULL COMMENT '所属项目',
    name            VARCHAR(128) NOT NULL COMMENT '仓库显示名',
    repo_url        VARCHAR(512) NOT NULL COMMENT 'Git 地址，支持 http/https/ssh',
    protocol        VARCHAR(16)  NOT NULL DEFAULT 'HTTPS' COMMENT 'HTTPS/SSH',
    default_branch  VARCHAR(128) NOT NULL DEFAULT 'main' COMMENT '默认分支',
    branch_pattern  VARCHAR(256) NULL COMMENT '扫描分支通配，如 release/*,main',
    credential_id   BIGINT       NULL COMMENT '凭证 ID，公开仓库为空',
    language        VARCHAR(16)  NULL COMMENT '主语言，取值见 language 枚举',
    sync_status     VARCHAR(16)  NOT NULL DEFAULT 'IDLE' COMMENT 'IDLE/SYNCING/SUCCESS/FAILED',
    last_sync_at    DATETIME(3)  NULL COMMENT '最近成功同步时间',
    last_sync_error VARCHAR(512) NULL COMMENT '最近失败原因，最多 512 字符',
    webhook_id      VARCHAR(64)  NULL COMMENT '远端 Webhook ID，用于注销',
    webhook_secret  VARCHAR(128) NULL COMMENT 'Webhook 验签密钥，加密存储',
    auto_scan       TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '提交触发自动扫描开关',
    status          SMALLINT     NOT NULL DEFAULT 1 COMMENT '1 启用 0 停用',
    created_by      BIGINT       NULL COMMENT '创建人用户 ID',
    created_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by      BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at      DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted         TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    KEY idx_repo_project (project_id, status),
    KEY idx_repo_sync_status (sync_status, last_sync_at),
    KEY idx_repo_url (repo_url(191)),
    UNIQUE KEY uk_repo_url_project (project_id, repo_url, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='代码仓库表';

-- ---------------------------------------------------------------------
-- 表 11/55  repo_branch  仓库分支（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE repo_branch (
    id             BIGINT       NOT NULL COMMENT '雪花主键',
    repo_id        BIGINT       NOT NULL COMMENT '仓库 ID',
    project_id     BIGINT       NOT NULL COMMENT '项目 ID，冗余便于按项目检索',
    branch_name    VARCHAR(128) NOT NULL COMMENT '分支名，如 main、release/1.0',
    is_default     TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '1 仓库默认分支',
    commit_id      VARCHAR(64)  NULL COMMENT '最新提交完整 SHA',
    commit_short   VARCHAR(16)  NULL COMMENT '最新提交短 SHA，界面展示',
    commit_message VARCHAR(512) NULL COMMENT '最新提交说明',
    committer      VARCHAR(64)  NULL COMMENT '最新提交作者',
    committed_at   DATETIME(3)  NULL COMMENT '最新提交时间',
    last_sync_at   DATETIME(3)  NULL COMMENT '最近同步时间',
    status         SMALLINT     NOT NULL DEFAULT 1 COMMENT '1 生效 0 已删除分支',
    created_by     BIGINT       NULL COMMENT '创建人用户 ID',
    created_at     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by     BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at     DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted        TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_branch_repo_name (repo_id, branch_name, deleted),
    KEY idx_branch_project (project_id, status),
    KEY idx_branch_commit (commit_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='仓库分支表';

-- ---------------------------------------------------------------------
-- 表 12/55  repo_credential  仓库凭证（不分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE repo_credential (
    id                BIGINT      NOT NULL COMMENT '雪花主键',
    project_id        BIGINT      NOT NULL COMMENT '所属项目，凭证不跨项目复用',
    name              VARCHAR(64) NOT NULL COMMENT '凭证名称',
    auth_type         VARCHAR(16) NOT NULL COMMENT 'PASSWORD/SSH_KEY/TOKEN',
    username          VARCHAR(64) NULL COMMENT '用户名，SSH 场景为 git',
    credential_cipher TEXT        NOT NULL COMMENT 'AES-256-GCM 密文（Base64）',
    key_version       SMALLINT    NOT NULL DEFAULT 1 COMMENT '主密钥版本，用于轮换',
    mask_value        VARCHAR(32) NOT NULL COMMENT '展示掩码，如 MASK-abcd',
    expire_at         DATETIME(3) NULL COMMENT '凭证到期时间，到期前 7 天告警',
    last_used_at      DATETIME(3) NULL COMMENT '最近使用时间',
    created_by        BIGINT      NULL COMMENT '创建人用户 ID',
    created_at        DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by        BIGINT      NULL COMMENT '最后修改人用户 ID',
    updated_at        DATETIME(3) NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted           TINYINT(1)  NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    KEY idx_cred_project (project_id),
    KEY idx_cred_expire (expire_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='仓库凭证表';

-- ---------------------------------------------------------------------
-- 表 13/55  repo_sync_log  仓库同步记录（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE repo_sync_log (
    id           BIGINT        NOT NULL COMMENT '雪花主键',
    repo_id      BIGINT        NOT NULL COMMENT '仓库 ID',
    project_id   BIGINT        NOT NULL COMMENT '项目 ID',
    sync_type    VARCHAR(16)   NOT NULL DEFAULT 'MANUAL' COMMENT '同步方式 MANUAL/SCHEDULE/WEBHOOK',
    status       VARCHAR(16)   NOT NULL DEFAULT 'RUNNING' COMMENT 'RUNNING/SUCCESS/FAILED',
    branch_count INTEGER       NOT NULL DEFAULT 0 COMMENT '本次同步分支数',
    commit_id    VARCHAR(64)   NULL COMMENT '本次拉取的最新提交',
    duration_ms  INTEGER       NOT NULL DEFAULT 0 COMMENT '耗时毫秒',
    error_msg    VARCHAR(1024) NULL COMMENT '失败原因摘要',
    started_at   DATETIME(3)   NULL COMMENT '开始时间',
    finished_at  DATETIME(3)   NULL COMMENT '结束时间',
    created_by   BIGINT        NULL COMMENT '创建人用户 ID',
    created_at   DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by   BIGINT        NULL COMMENT '最后修改人用户 ID',
    updated_at   DATETIME(3)   NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted      TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    KEY idx_sync_repo_time (repo_id, created_at),
    KEY idx_sync_status (status, started_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='仓库同步记录表';

-- ---------------------------------------------------------------------
-- 表 14/55  scan_task  扫描任务定义（不分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE scan_task (
    id              BIGINT       NOT NULL COMMENT '雪花主键',
    task_no         VARCHAR(32)  NOT NULL COMMENT '任务编号 T+yyyMMdd+4 位序号',
    project_id      BIGINT       NOT NULL COMMENT '所属项目',
    repo_id         BIGINT       NOT NULL COMMENT '目标仓库',
    name            VARCHAR(128) NOT NULL COMMENT '任务名称',
    branch          VARCHAR(128) NOT NULL COMMENT '目标分支',
    scan_scope      VARCHAR(16)  NOT NULL DEFAULT 'INCREMENTAL' COMMENT 'INCREMENTAL/FULL',
    trigger_type    VARCHAR(16)  NOT NULL DEFAULT 'MANUAL' COMMENT 'MANUAL/COMMIT/SCHEDULE/PIPELINE',
    cron_expr       VARCHAR(64)  NULL COMMENT '定时触发的 Cron 表达式',
    rule_set_id     BIGINT       NULL COMMENT '规则集，空则用项目绑定规则集',
    gate_config_id  BIGINT       NULL COMMENT '门禁配置',
    path_include    VARCHAR(512) NULL COMMENT '包含路径通配，逗号分隔',
    path_exclude    VARCHAR(512) NULL COMMENT '排除路径通配',
    timeout_seconds INTEGER      NOT NULL DEFAULT 3600 COMMENT '执行超时时间',
    priority        SMALLINT     NOT NULL DEFAULT 5 COMMENT '优先级 1 最高 9 最低',
    enabled         TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '是否启用',
    created_by      BIGINT       NULL COMMENT '创建人用户 ID',
    created_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by      BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at      DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted         TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_scan_task_no (task_no, deleted),
    KEY idx_task_project (project_id, enabled),
    KEY idx_task_dispatch (enabled, priority, repo_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='扫描任务定义表';

-- ---------------------------------------------------------------------
-- 表 15/55  scan_run  执行记录（RANGE COLUMNS 月分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE scan_run (
    id                 BIGINT       NOT NULL COMMENT '雪花主键',
    run_no             VARCHAR(32)  NOT NULL COMMENT '执行编号 R+yyyMMdd+6 位序号',
    task_id            BIGINT       NOT NULL COMMENT '任务定义 ID',
    project_id         BIGINT       NOT NULL COMMENT '项目 ID（冗余，便于分区内查询）',
    repo_id            BIGINT       NOT NULL COMMENT '仓库 ID',
    branch             VARCHAR(128) NOT NULL COMMENT '扫描分支',
    base_commit        VARCHAR(64)  NULL COMMENT '增量基线 commit',
    head_commit        VARCHAR(64)  NULL COMMENT '本次扫描 commit',
    scan_scope         VARCHAR(16)  NOT NULL COMMENT 'INCREMENTAL/FULL',
    trigger_type       VARCHAR(16)  NOT NULL COMMENT '触发方式',
    status             VARCHAR(16)  NOT NULL DEFAULT 'QUEUED' COMMENT 'QUEUED/RUNNING/SUCCESS/FAILED/TIMEOUT/CANCELED',
    stage              VARCHAR(32)  NULL COMMENT '当前阶段名，用于断点续跑',
    queued_at          DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '入队时间',
    started_at         DATETIME(3)  NULL COMMENT '开始执行时间',
    finished_at        DATETIME(3)  NULL COMMENT '结束时间',
    file_total         INTEGER      NOT NULL DEFAULT 0 COMMENT '待扫描文件数',
    file_scanned       INTEGER      NOT NULL DEFAULT 0 COMMENT '已扫描文件数',
    issue_total        INTEGER      NOT NULL DEFAULT 0 COMMENT '命中问题数',
    new_issue_total    INTEGER      NOT NULL DEFAULT 0 COMMENT '新增问题数',
    rule_snapshot_json JSON         NOT NULL COMMENT '启用规则与参数快照，含 hash 键',
    rule_snapshot_hash CHAR(64)     GENERATED ALWAYS AS (json_unquote(json_extract(rule_snapshot_json, '$.hash'))) STORED COMMENT '规则快照 SHA-256，由 rule_snapshot_json 的 $.hash 生成',
    gate_result        VARCHAR(16)  NULL COMMENT 'PASS/BLOCK/WARN/NOT_READY',
    fail_reason        VARCHAR(512) NULL COMMENT '失败原因摘要',
    created_by         BIGINT       NULL COMMENT '创建人用户 ID',
    created_at         DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by         BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at         DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted            TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id, created_at),
    UNIQUE KEY uk_scan_run_no (run_no, created_at),
    KEY idx_run_repo_status (repo_id, status, created_at),
    KEY idx_run_task_time (task_id, created_at),
    KEY idx_run_gate (project_id, gate_result, created_at),
    KEY idx_run_snapshot_hash (rule_snapshot_hash)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='执行记录表'
PARTITION BY RANGE COLUMNS(created_at) (
    PARTITION p202601 VALUES LESS THAN ('2026-02-01 00:00:00'),
    PARTITION p202602 VALUES LESS THAN ('2026-03-01 00:00:00'),
    PARTITION p202603 VALUES LESS THAN ('2026-04-01 00:00:00'),
    PARTITION p202604 VALUES LESS THAN ('2026-05-01 00:00:00'),
    PARTITION p202605 VALUES LESS THAN ('2026-06-01 00:00:00'),
    PARTITION p202606 VALUES LESS THAN ('2026-07-01 00:00:00'),
    PARTITION p202607 VALUES LESS THAN ('2026-08-01 00:00:00'),
    PARTITION p202608 VALUES LESS THAN ('2026-09-01 00:00:00'),
    PARTITION p202609 VALUES LESS THAN ('2026-10-01 00:00:00'),
    PARTITION p202610 VALUES LESS THAN ('2026-11-01 00:00:00'),
    PARTITION p202611 VALUES LESS THAN ('2026-12-01 00:00:00'),
    PARTITION p202612 VALUES LESS THAN ('2027-01-01 00:00:00'),
    PARTITION p202701 VALUES LESS THAN ('2027-02-01 00:00:00'),
    PARTITION p202702 VALUES LESS THAN ('2027-03-01 00:00:00'),
    PARTITION p202703 VALUES LESS THAN ('2027-04-01 00:00:00'),
    PARTITION p202704 VALUES LESS THAN ('2027-05-01 00:00:00'),
    PARTITION p202705 VALUES LESS THAN ('2027-06-01 00:00:00'),
    PARTITION p202706 VALUES LESS THAN ('2027-07-01 00:00:00'),
    PARTITION p202707 VALUES LESS THAN ('2027-08-01 00:00:00'),
    PARTITION p202708 VALUES LESS THAN ('2027-09-01 00:00:00'),
    PARTITION p202709 VALUES LESS THAN ('2027-10-01 00:00:00'),
    PARTITION p202710 VALUES LESS THAN ('2027-11-01 00:00:00'),
    PARTITION p202711 VALUES LESS THAN ('2027-12-01 00:00:00'),
    PARTITION p202712 VALUES LESS THAN ('2028-01-01 00:00:00')
);

-- ---------------------------------------------------------------------
-- 表 16/55  scan_run_stage  执行阶段（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE scan_run_stage (
    id          BIGINT        NOT NULL COMMENT '雪花主键',
    run_id      BIGINT        NOT NULL COMMENT '执行记录 ID',
    project_id  BIGINT        NOT NULL COMMENT '项目 ID，冗余便于按项目统计',
    stage_code  VARCHAR(32)   NOT NULL COMMENT '阶段编码 PULL/PARSE/ENGINE/NORMALIZE/GATE/REPORT',
    stage_name  VARCHAR(64)   NOT NULL COMMENT '阶段中文名',
    seq_no      INTEGER       NOT NULL DEFAULT 0 COMMENT '阶段顺序号，从 1 开始',
    status      VARCHAR(16)   NOT NULL DEFAULT 'QUEUED' COMMENT 'QUEUED/RUNNING/SUCCESS/FAILED/SKIPPED',
    progress    SMALLINT      NOT NULL DEFAULT 0 COMMENT '阶段进度百分比 0-100',
    started_at  DATETIME(3)   NULL COMMENT '开始时间',
    finished_at DATETIME(3)   NULL COMMENT '结束时间',
    cost_ms     INTEGER       NOT NULL DEFAULT 0 COMMENT '耗时毫秒',
    detail_json JSON          NULL COMMENT '阶段明细，如引擎命中数与时序',
    error_msg   VARCHAR(1024) NULL COMMENT '失败原因摘要',
    created_by  BIGINT        NULL COMMENT '创建人用户 ID',
    created_at  DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by  BIGINT        NULL COMMENT '最后修改人用户 ID',
    updated_at  DATETIME(3)   NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted     TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    KEY idx_stage_run (run_id, seq_no),
    KEY idx_stage_status (status, started_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='执行阶段表';

-- ---------------------------------------------------------------------
-- 表 17/55  scan_run_file  执行文件明细（RANGE COLUMNS 月分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE scan_run_file (
    id            BIGINT        NOT NULL COMMENT '雪花主键',
    run_id        BIGINT        NOT NULL COMMENT '执行记录 ID',
    file_path     VARCHAR(1024) NOT NULL COMMENT '仓库内相对路径',
    file_hash     VARCHAR(64)   NOT NULL COMMENT '文件内容 SHA-256',
    language      VARCHAR(16)   NULL COMMENT '识别语言',
    line_total    INTEGER       NOT NULL DEFAULT 0 COMMENT '总行数',
    line_analyzed INTEGER       NOT NULL DEFAULT 0 COMMENT '实际分析行数',
    issue_count   INTEGER       NOT NULL DEFAULT 0 COMMENT '命中数',
    engine_code   VARCHAR(32)   NULL COMMENT '执行引擎',
    status        VARCHAR(16)   NOT NULL DEFAULT 'OK' COMMENT 'OK/SKIPPED/FAILED',
    cost_ms       INTEGER       NOT NULL DEFAULT 0 COMMENT '单文件耗时毫秒',
    skip_reason   VARCHAR(128)  NULL COMMENT '跳过原因：二进制/超限/排除',
    created_by    BIGINT        NULL COMMENT '创建人用户 ID',
    created_at    DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by    BIGINT        NULL COMMENT '最后修改人用户 ID',
    updated_at    DATETIME(3)   NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted       TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id, created_at),
    KEY idx_run_file_run (run_id, status),
    KEY idx_run_file_hash (file_hash),
    KEY idx_run_file_path (run_id, file_path(191))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='执行文件明细表'
PARTITION BY RANGE COLUMNS(created_at) (
    PARTITION p202601 VALUES LESS THAN ('2026-02-01 00:00:00'),
    PARTITION p202602 VALUES LESS THAN ('2026-03-01 00:00:00'),
    PARTITION p202603 VALUES LESS THAN ('2026-04-01 00:00:00'),
    PARTITION p202604 VALUES LESS THAN ('2026-05-01 00:00:00'),
    PARTITION p202605 VALUES LESS THAN ('2026-06-01 00:00:00'),
    PARTITION p202606 VALUES LESS THAN ('2026-07-01 00:00:00'),
    PARTITION p202607 VALUES LESS THAN ('2026-08-01 00:00:00'),
    PARTITION p202608 VALUES LESS THAN ('2026-09-01 00:00:00'),
    PARTITION p202609 VALUES LESS THAN ('2026-10-01 00:00:00'),
    PARTITION p202610 VALUES LESS THAN ('2026-11-01 00:00:00'),
    PARTITION p202611 VALUES LESS THAN ('2026-12-01 00:00:00'),
    PARTITION p202612 VALUES LESS THAN ('2027-01-01 00:00:00'),
    PARTITION p202701 VALUES LESS THAN ('2027-02-01 00:00:00'),
    PARTITION p202702 VALUES LESS THAN ('2027-03-01 00:00:00'),
    PARTITION p202703 VALUES LESS THAN ('2027-04-01 00:00:00'),
    PARTITION p202704 VALUES LESS THAN ('2027-05-01 00:00:00'),
    PARTITION p202705 VALUES LESS THAN ('2027-06-01 00:00:00'),
    PARTITION p202706 VALUES LESS THAN ('2027-07-01 00:00:00'),
    PARTITION p202707 VALUES LESS THAN ('2027-08-01 00:00:00'),
    PARTITION p202708 VALUES LESS THAN ('2027-09-01 00:00:00'),
    PARTITION p202709 VALUES LESS THAN ('2027-10-01 00:00:00'),
    PARTITION p202710 VALUES LESS THAN ('2027-11-01 00:00:00'),
    PARTITION p202711 VALUES LESS THAN ('2027-12-01 00:00:00'),
    PARTITION p202712 VALUES LESS THAN ('2028-01-01 00:00:00')
);

-- ---------------------------------------------------------------------
-- 表 18/55  scan_artifact  源码包与中间产物（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE scan_artifact (
    id            BIGINT       NOT NULL COMMENT '雪花主键',
    run_id        BIGINT       NOT NULL COMMENT '执行记录 ID',
    project_id    BIGINT       NOT NULL COMMENT '项目 ID',
    artifact_type VARCHAR(16)  NOT NULL COMMENT '产物类型 SOURCE/SARIF/REPORT/PATCH',
    file_name     VARCHAR(256) NOT NULL COMMENT '文件名',
    storage_path  VARCHAR(512) NOT NULL COMMENT '对象存储键或本地相对路径',
    file_size     BIGINT       NOT NULL DEFAULT 0 COMMENT '字节数',
    checksum      CHAR(64)     NOT NULL COMMENT '文件 SHA-256',
    expire_at     DATETIME(3)  NULL COMMENT '保留到期时间，空为长期',
    created_by    BIGINT       NULL COMMENT '创建人用户 ID',
    created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by    BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at    DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted       TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    KEY idx_artifact_run (run_id, artifact_type),
    KEY idx_artifact_expire (expire_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='源码包与中间产物表';

-- ---------------------------------------------------------------------
-- 表 19/55  eng_engine  引擎注册（不分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE eng_engine (
    id              BIGINT        NOT NULL COMMENT '雪花主键',
    engine_code     VARCHAR(32)   NOT NULL COMMENT '引擎编码 semgrep/pmd/eslint/bandit/golangci/trivy/metric',
    name            VARCHAR(64)   NOT NULL COMMENT '引擎名称',
    engine_type     VARCHAR(16)   NOT NULL COMMENT 'SAST/SCA/METRIC',
    language_scope  VARCHAR(64)   NOT NULL COMMENT '覆盖语言，逗号分隔',
    runtime         VARCHAR(16)   NOT NULL DEFAULT 'PROCESS' COMMENT 'PROCESS/CONTAINER',
    image_ref       VARCHAR(256)  NULL COMMENT '容器镜像地址，离线版为本地 tar',
    command_tpl     VARCHAR(1024) NULL COMMENT '命令行模板，变量 {target}{outfile}',
    cpu_limit       DECIMAL(4,2)  NOT NULL DEFAULT 1.00 COMMENT 'CPU 核数上限',
    mem_limit_mb    INTEGER       NOT NULL DEFAULT 1024 COMMENT '内存上限 MB',
    timeout_seconds INTEGER       NOT NULL DEFAULT 900 COMMENT '单次执行超时',
    health_status   VARCHAR(16)   NOT NULL DEFAULT 'UP' COMMENT 'UP/DOWN/DEGRADED',
    created_by      BIGINT        NULL COMMENT '创建人用户 ID',
    created_at      DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by      BIGINT        NULL COMMENT '最后修改人用户 ID',
    updated_at      DATETIME(3)   NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted         TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_eng_code (engine_code, deleted),
    KEY idx_eng_health (health_status, engine_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='引擎注册表';

-- ---------------------------------------------------------------------
-- 表 20/55  eng_engine_version  引擎版本（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE eng_engine_version (
    id           BIGINT       NOT NULL COMMENT '雪花主键',
    engine_id    BIGINT       NOT NULL COMMENT '引擎 ID，引用 eng_engine',
    engine_code  VARCHAR(32)  NOT NULL COMMENT '引擎编码冗余列',
    version      VARCHAR(32)  NOT NULL COMMENT '引擎版本，语义化版本',
    image_ref    VARCHAR(256) NULL COMMENT '容器镜像地址或本地 tar 名',
    binary_path  VARCHAR(512) NULL COMMENT '可执行文件路径',
    checksum     CHAR(64)     NULL COMMENT '产物 SHA-256，用于完整性校验',
    rule_count   INTEGER      NOT NULL DEFAULT 0 COMMENT '该版本内置规则数',
    is_current   TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '1 当前生效版本',
    released_at  DATETIME(3)  NULL COMMENT '发布或导入时间',
    status       VARCHAR(16)  NOT NULL DEFAULT 'AVAILABLE' COMMENT 'AVAILABLE/ACTIVE/DEPRECATED/FAILED',
    created_by   BIGINT       NULL COMMENT '创建人用户 ID',
    created_at   DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by   BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at   DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted      TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_eng_version (engine_code, version, deleted),
    KEY idx_eng_version_current (engine_code, is_current)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='引擎版本表';

-- ---------------------------------------------------------------------
-- 表 21/55  rule_pack  规则包（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE rule_pack (
    id            BIGINT       NOT NULL COMMENT '雪花主键',
    pack_code     VARCHAR(64)  NOT NULL COMMENT '规则包编码，如 PACK-BUILTIN',
    pack_name     VARCHAR(128) NOT NULL COMMENT '规则包名称',
    pack_type     VARCHAR(16)  NOT NULL COMMENT '包类型 BUILTIN/OFFLINE/ONLINE/CUSTOM',
    version       VARCHAR(32)  NOT NULL COMMENT '包版本，语义化版本',
    source        VARCHAR(16)  NOT NULL DEFAULT 'BUILTIN' COMMENT '来源 BUILTIN/IMPORT/SUBSCRIBE',
    status        VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/INACTIVE/ROLLED_BACK',
    item_count    INTEGER      NOT NULL DEFAULT 0 COMMENT '包含规则条目数',
    signature_alg VARCHAR(16)  NULL COMMENT '签名算法 ECDSA-P256/SM2',
    signature     TEXT         NULL COMMENT 'Base64 签名值，内置包为空',
    checksum      CHAR(64)     NULL COMMENT '包文件 SHA-256',
    published_at  DATETIME(3)  NULL COMMENT '发布时间',
    remark        VARCHAR(512) NULL COMMENT '说明与变更摘要',
    created_by    BIGINT       NULL COMMENT '创建人用户 ID',
    created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by    BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at    DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted       TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_pack_code_version (pack_code, version, deleted),
    KEY idx_pack_type_status (pack_type, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='规则包表';

-- ---------------------------------------------------------------------
-- 表 22/55  rule_pack_item  规则包条目（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE rule_pack_item (
    id           BIGINT       NOT NULL COMMENT '雪花主键',
    pack_id      BIGINT       NOT NULL COMMENT '规则包 ID',
    rule_id      VARCHAR(48)  NOT NULL COMMENT '规则 ID，如 CS-JAVA-SQLI-001',
    rule_name    VARCHAR(128) NOT NULL COMMENT '规则名称快照',
    language     VARCHAR(16)  NULL COMMENT '语言枚举快照',
    category     VARCHAR(16)  NULL COMMENT '检测维度快照',
    severity     VARCHAR(16)  NULL COMMENT '风险等级快照',
    action       VARCHAR(16)  NOT NULL DEFAULT 'UPSERT' COMMENT '包内动作 ADD/UPDATE/DELETE/UPSERT',
    payload_json JSON         NULL COMMENT '规则完整载荷，导入时用于落库',
    sort_no      INTEGER      NOT NULL DEFAULT 0 COMMENT '包内排序号',
    created_by   BIGINT       NULL COMMENT '创建人用户 ID',
    created_at   DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by   BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at   DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted      TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_pack_item (pack_id, rule_id, deleted),
    KEY idx_pack_item_rule (rule_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='规则包条目表';

-- ---------------------------------------------------------------------
-- 表 23/55  rule_definition  规则定义（不分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE rule_definition (
    id             BIGINT       NOT NULL COMMENT '雪花主键',
    rule_id        VARCHAR(48)  NOT NULL COMMENT '规则 ID，如 CS-JAVA-SQLI-001',
    name           VARCHAR(128) NOT NULL COMMENT '规则名称',
    engine_code    VARCHAR(32)  NOT NULL COMMENT '执行引擎',
    language       VARCHAR(16)  NOT NULL COMMENT '语言枚举',
    category       VARCHAR(16)  NOT NULL COMMENT 'STYLE/QUALITY/SECURITY/DEPEND/SECRET',
    severity       VARCHAR(16)  NOT NULL COMMENT 'CRITICAL/HIGH/MEDIUM/LOW/INFO',
    cwe_id         VARCHAR(32)  NULL COMMENT 'CWE 编号',
    description    TEXT         NULL COMMENT '规则说明',
    remediation    TEXT         NULL COMMENT '修复建议',
    pattern_json   TEXT         NOT NULL COMMENT '检测模式或查询语句',
    param_schema   TEXT         NULL COMMENT '参数定义 JSON Schema',
    default_params TEXT         NULL COMMENT '默认参数值',
    pack_id        BIGINT       NULL COMMENT '所属规则包',
    builtin        TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '1 内置 0 自定义',
    status         SMALLINT     NOT NULL DEFAULT 1 COMMENT '1 启用 0 停用',
    version        INTEGER      NOT NULL DEFAULT 1 COMMENT '规则版本号',
    created_by     BIGINT       NULL COMMENT '创建人用户 ID',
    created_at     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by     BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at     DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted        TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_rule_definition_rule (rule_id, deleted),
    KEY idx_rule_lang_cat (language, category, severity),
    KEY idx_rule_pack (pack_id, status),
    FULLTEXT KEY ft_rule_name_desc (name, description) WITH PARSER ngram
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='规则定义表';

-- ---------------------------------------------------------------------
-- 表 24/55  rule_set  规则集（不分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE rule_set (
    id             BIGINT      NOT NULL COMMENT '雪花主键',
    name           VARCHAR(64) NOT NULL COMMENT '规则集名称',
    code           VARCHAR(32) NOT NULL COMMENT '规则集编码',
    org_id         BIGINT      NULL COMMENT '所属组织，空为全局',
    scope          VARCHAR(16) NOT NULL DEFAULT 'GLOBAL' COMMENT 'GLOBAL/ORG/PROJECT',
    language_scope VARCHAR(64) NULL COMMENT '语言范围',
    gate_config_id BIGINT      NULL COMMENT '默认门禁配置',
    is_default     TINYINT(1)  NOT NULL DEFAULT 0 COMMENT '是否默认规则集，全局唯一',
    version        INTEGER     NOT NULL DEFAULT 1 COMMENT '规则集版本，变更即递增',
    status         SMALLINT    NOT NULL DEFAULT 1 COMMENT '1 启用 0 停用',
    created_by     BIGINT      NULL COMMENT '创建人用户 ID',
    created_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by     BIGINT      NULL COMMENT '最后修改人用户 ID',
    updated_at     DATETIME(3) NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted        TINYINT(1)  NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_rule_set_code (code, deleted),
    KEY idx_ruleset_default (is_default, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='规则集表';

-- ---------------------------------------------------------------------
-- 表 25/55  rule_set_item  规则集启用项（不分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE rule_set_item (
    id                BIGINT      NOT NULL COMMENT '雪花主键',
    rule_set_id       BIGINT      NOT NULL COMMENT '规则集 ID',
    rule_id           VARCHAR(48) NOT NULL COMMENT '规则 ID',
    enabled           TINYINT(1)  NOT NULL DEFAULT 1 COMMENT '1 启用 0 停用',
    severity_override VARCHAR(16) NULL COMMENT '等级覆盖，空则用规则默认',
    param_override    TEXT        NULL COMMENT '参数覆盖 JSON',
    sort_no           INTEGER     NOT NULL DEFAULT 0 COMMENT '排序号',
    created_by        BIGINT      NULL COMMENT '创建人用户 ID',
    created_at        DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by        BIGINT      NULL COMMENT '最后修改人用户 ID',
    updated_at        DATETIME(3) NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted           TINYINT(1)  NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_set_item (rule_set_id, rule_id, deleted),
    KEY idx_set_item_rule (rule_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='规则集启用项表';

-- ---------------------------------------------------------------------
-- 表 26/55  rule_param  规则参数覆盖（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE rule_param (
    id          BIGINT       NOT NULL COMMENT '雪花主键',
    rule_id     VARCHAR(48)  NOT NULL COMMENT '规则 ID',
    rule_set_id BIGINT       NULL COMMENT '规则集 ID，空为规则级默认值',
    param_key   VARCHAR(64)  NOT NULL COMMENT '参数名，与 param_schema 对应',
    param_value VARCHAR(512) NULL COMMENT '参数值，复杂结构以 JSON 文本存储',
    value_type  VARCHAR(16)  NOT NULL DEFAULT 'STRING' COMMENT '值类型 STRING/NUMBER/BOOLEAN/JSON',
    description VARCHAR(256) NULL COMMENT '参数说明',
    created_by  BIGINT       NULL COMMENT '创建人用户 ID',
    created_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by  BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at  DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted     TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_rule_param (rule_id, rule_set_id, param_key, deleted),
    KEY idx_param_set (rule_set_id),
    KEY idx_param_rule (rule_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='规则参数覆盖表';

-- ---------------------------------------------------------------------
-- 表 27/55  rule_exclusion  黑白名单（不分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE rule_exclusion (
    id             BIGINT       NOT NULL COMMENT '雪花主键',
    project_id     BIGINT       NOT NULL COMMENT '所属项目',
    repo_id        BIGINT       NULL COMMENT '仓库，空为项目级',
    exclusion_type VARCHAR(16)  NOT NULL COMMENT 'WHITE/BLACK',
    match_type     VARCHAR(16)  NOT NULL COMMENT 'PATH/DIR/RULE/FILE',
    match_value    VARCHAR(512) NOT NULL COMMENT '匹配值，支持 * 通配',
    rule_id        VARCHAR(48)  NULL COMMENT '关联规则 ID，按规则排除时必填',
    reason         VARCHAR(512) NOT NULL COMMENT '申请理由，必填',
    effective_from DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '生效时间',
    effective_to   DATETIME(3)  NOT NULL COMMENT '失效时间，最长 180 天',
    status         VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/EXPIRED/REVOKED',
    approver_id    BIGINT       NULL COMMENT '审批人',
    created_by     BIGINT       NULL COMMENT '创建人用户 ID',
    created_at     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by     BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at     DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted        TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    KEY idx_excl_project (project_id, status, effective_to),
    KEY idx_excl_match (match_type, match_value(191))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='黑白名单表';

-- ---------------------------------------------------------------------
-- 表 28/55  rule_change_log  规则变更记录（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE rule_change_log (
    id            BIGINT       NOT NULL COMMENT '雪花主键',
    rule_id       VARCHAR(48)  NOT NULL COMMENT '规则 ID',
    rule_set_id   BIGINT       NULL COMMENT '规则集 ID，规则集变更时填写',
    change_type   VARCHAR(16)  NOT NULL COMMENT '变更类型 CREATE/UPDATE/DELETE/IMPORT/ROLLBACK',
    field_name    VARCHAR(64)  NULL COMMENT '变更字段名，整体变更为空',
    before_value  TEXT         NULL COMMENT '变更前值',
    after_value   TEXT         NULL COMMENT '变更后值',
    operator_id   BIGINT       NULL COMMENT '操作人用户 ID',
    operator_name VARCHAR(64)  NULL COMMENT '操作人名称快照',
    reason        VARCHAR(512) NULL COMMENT '变更理由',
    created_by    BIGINT       NULL COMMENT '创建人用户 ID',
    created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by    BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at    DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted       TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    KEY idx_rule_change_rule (rule_id, created_at),
    KEY idx_rule_change_type (change_type, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='规则变更记录表';

-- ---------------------------------------------------------------------
-- 表 29/55  iss_issue  问题（RANGE COLUMNS 月分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE iss_issue (
    id              BIGINT        NOT NULL COMMENT '雪花主键',
    issue_no        VARCHAR(32)   NOT NULL COMMENT '问题编号 I+yyyMMdd+6 位序号',
    fingerprint     VARCHAR(64)   NOT NULL COMMENT 'SHA-256(ruleId+路径+contextSimHash)',
    occurrence_hash VARCHAR(64)   NOT NULL COMMENT '命中内容哈希，区分同文件同规则多实例',
    run_id          BIGINT        NOT NULL COMMENT '首次命中的执行记录',
    last_run_id     BIGINT        NULL COMMENT '最近命中的执行记录',
    project_id      BIGINT        NOT NULL COMMENT '项目 ID',
    repo_id         BIGINT        NOT NULL COMMENT '仓库 ID',
    rule_id         VARCHAR(48)   NOT NULL COMMENT '规则 ID',
    rule_name       VARCHAR(128)  NOT NULL COMMENT '规则名称快照',
    severity        VARCHAR(16)   NOT NULL COMMENT '风险等级枚举',
    category        VARCHAR(16)   NOT NULL COMMENT '检测维度枚举',
    language        VARCHAR(16)   NULL COMMENT '语言枚举',
    file_path       VARCHAR(1024) NOT NULL COMMENT '仓库内相对路径',
    line_start      INTEGER       NOT NULL DEFAULT 0 COMMENT '起始行',
    line_end        INTEGER       NOT NULL DEFAULT 0 COMMENT '结束行',
    code_snippet    TEXT          NULL COMMENT '命中代码片段，最多 2000 字符',
    context_simhash BIGINT        NOT NULL DEFAULT 0 COMMENT '上下文 SimHash64',
    is_baseline     TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '1 基线问题 0 新增',
    status          VARCHAR(16)   NOT NULL DEFAULT 'OPEN' COMMENT '问题状态枚举',
    assignee_id     BIGINT        NULL COMMENT '责任人',
    waiver_id       BIGINT        NULL COMMENT '生效豁免 ID',
    first_found_at  DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '首次发现时间',
    last_found_at   DATETIME(3)   NULL COMMENT '最近命中时间',
    retest_count    SMALLINT      NOT NULL DEFAULT 0 COMMENT '复测次数',
    created_by      BIGINT        NULL COMMENT '创建人用户 ID',
    created_at      DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by      BIGINT        NULL COMMENT '最后修改人用户 ID',
    updated_at      DATETIME(3)   NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted         TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id, created_at),
    KEY idx_issue_no (issue_no, created_at),
    KEY idx_issue_fp (fingerprint, created_at),
    KEY idx_issue_project_status (project_id, status, severity, created_at),
    KEY idx_issue_assignee (assignee_id, status),
    KEY idx_issue_rule (rule_id, created_at),
    KEY idx_issue_path (project_id, file_path(191))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='问题表'
PARTITION BY RANGE COLUMNS(created_at)
SUBPARTITION BY HASH(id) SUBPARTITIONS 16 (
    PARTITION p202601 VALUES LESS THAN ('2026-02-01 00:00:00'),
    PARTITION p202602 VALUES LESS THAN ('2026-03-01 00:00:00'),
    PARTITION p202603 VALUES LESS THAN ('2026-04-01 00:00:00'),
    PARTITION p202604 VALUES LESS THAN ('2026-05-01 00:00:00'),
    PARTITION p202605 VALUES LESS THAN ('2026-06-01 00:00:00'),
    PARTITION p202606 VALUES LESS THAN ('2026-07-01 00:00:00'),
    PARTITION p202607 VALUES LESS THAN ('2026-08-01 00:00:00'),
    PARTITION p202608 VALUES LESS THAN ('2026-09-01 00:00:00'),
    PARTITION p202609 VALUES LESS THAN ('2026-10-01 00:00:00'),
    PARTITION p202610 VALUES LESS THAN ('2026-11-01 00:00:00'),
    PARTITION p202611 VALUES LESS THAN ('2026-12-01 00:00:00'),
    PARTITION p202612 VALUES LESS THAN ('2027-01-01 00:00:00'),
    PARTITION p202701 VALUES LESS THAN ('2027-02-01 00:00:00'),
    PARTITION p202702 VALUES LESS THAN ('2027-03-01 00:00:00'),
    PARTITION p202703 VALUES LESS THAN ('2027-04-01 00:00:00'),
    PARTITION p202704 VALUES LESS THAN ('2027-05-01 00:00:00'),
    PARTITION p202705 VALUES LESS THAN ('2027-06-01 00:00:00'),
    PARTITION p202706 VALUES LESS THAN ('2027-07-01 00:00:00'),
    PARTITION p202707 VALUES LESS THAN ('2027-08-01 00:00:00'),
    PARTITION p202708 VALUES LESS THAN ('2027-09-01 00:00:00'),
    PARTITION p202709 VALUES LESS THAN ('2027-10-01 00:00:00'),
    PARTITION p202710 VALUES LESS THAN ('2027-11-01 00:00:00'),
    PARTITION p202711 VALUES LESS THAN ('2027-12-01 00:00:00'),
    PARTITION p202712 VALUES LESS THAN ('2028-01-01 00:00:00')
);

-- ---------------------------------------------------------------------
-- 表 30/55  iss_issue_event  问题流转事件（RANGE COLUMNS 月分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE iss_issue_event (
    id           BIGINT        NOT NULL COMMENT '雪花主键',
    issue_id     BIGINT        NOT NULL COMMENT '问题 ID',
    event_type   VARCHAR(32)   NOT NULL COMMENT 'CREATE/ASSIGN/MARK_FIXED/RETEST_PASS/RETEST_FAIL/CLOSE/REOPEN/FALSE_POSITIVE/WAIVE/COMMENT',
    from_status  VARCHAR(16)   NULL COMMENT '变更前状态',
    to_status    VARCHAR(16)   NULL COMMENT '变更后状态',
    operator_id  BIGINT        NOT NULL COMMENT '操作人',
    remark       VARCHAR(1024) NULL COMMENT '备注、误报理由或复测说明',
    payload_json JSON          NULL COMMENT '扩展载荷，如复测结果定位',
    created_by   BIGINT        NULL COMMENT '创建人用户 ID',
    created_at   DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by   BIGINT        NULL COMMENT '最后修改人用户 ID',
    updated_at   DATETIME(3)   NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted      TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id, created_at),
    KEY idx_event_issue (issue_id, created_at),
    KEY idx_event_type (event_type, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='问题流转事件表'
PARTITION BY RANGE COLUMNS(created_at) (
    PARTITION p202601 VALUES LESS THAN ('2026-02-01 00:00:00'),
    PARTITION p202602 VALUES LESS THAN ('2026-03-01 00:00:00'),
    PARTITION p202603 VALUES LESS THAN ('2026-04-01 00:00:00'),
    PARTITION p202604 VALUES LESS THAN ('2026-05-01 00:00:00'),
    PARTITION p202605 VALUES LESS THAN ('2026-06-01 00:00:00'),
    PARTITION p202606 VALUES LESS THAN ('2026-07-01 00:00:00'),
    PARTITION p202607 VALUES LESS THAN ('2026-08-01 00:00:00'),
    PARTITION p202608 VALUES LESS THAN ('2026-09-01 00:00:00'),
    PARTITION p202609 VALUES LESS THAN ('2026-10-01 00:00:00'),
    PARTITION p202610 VALUES LESS THAN ('2026-11-01 00:00:00'),
    PARTITION p202611 VALUES LESS THAN ('2026-12-01 00:00:00'),
    PARTITION p202612 VALUES LESS THAN ('2027-01-01 00:00:00'),
    PARTITION p202701 VALUES LESS THAN ('2027-02-01 00:00:00'),
    PARTITION p202702 VALUES LESS THAN ('2027-03-01 00:00:00'),
    PARTITION p202703 VALUES LESS THAN ('2027-04-01 00:00:00'),
    PARTITION p202704 VALUES LESS THAN ('2027-05-01 00:00:00'),
    PARTITION p202705 VALUES LESS THAN ('2027-06-01 00:00:00'),
    PARTITION p202706 VALUES LESS THAN ('2027-07-01 00:00:00'),
    PARTITION p202707 VALUES LESS THAN ('2027-08-01 00:00:00'),
    PARTITION p202708 VALUES LESS THAN ('2027-09-01 00:00:00'),
    PARTITION p202709 VALUES LESS THAN ('2027-10-01 00:00:00'),
    PARTITION p202710 VALUES LESS THAN ('2027-11-01 00:00:00'),
    PARTITION p202711 VALUES LESS THAN ('2027-12-01 00:00:00'),
    PARTITION p202712 VALUES LESS THAN ('2028-01-01 00:00:00')
);

-- ---------------------------------------------------------------------
-- 表 31/55  iss_issue_retest  问题复测（RANGE COLUMNS 月分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE iss_issue_retest (
    id          BIGINT       NOT NULL COMMENT '雪花主键',
    issue_id    BIGINT       NOT NULL COMMENT '问题 ID',
    run_id      BIGINT       NULL COMMENT '复测产生的执行记录',
    retest_no   SMALLINT     NOT NULL DEFAULT 1 COMMENT '第几次复测',
    status      VARCHAR(16)  NOT NULL DEFAULT 'QUEUED' COMMENT 'QUEUED/RUNNING/PASS/FAIL/ERROR',
    hit_count   SMALLINT     NOT NULL DEFAULT 0 COMMENT '复测命中次数，0 表示通过',
    file_hash   VARCHAR(64)  NULL COMMENT '复测时文件哈希',
    started_at  DATETIME(3)  NULL COMMENT '开始时间',
    finished_at DATETIME(3)  NULL COMMENT '结束时间',
    cost_ms     INTEGER      NOT NULL DEFAULT 0 COMMENT '耗时毫秒',
    fail_reason VARCHAR(512) NULL COMMENT '复测失败原因',
    created_by  BIGINT       NULL COMMENT '创建人用户 ID',
    created_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by  BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at  DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted     TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id, created_at),
    KEY idx_retest_issue (issue_id, retest_no),
    KEY idx_retest_status (status, started_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='问题复测表'
PARTITION BY RANGE COLUMNS(created_at) (
    PARTITION p202601 VALUES LESS THAN ('2026-02-01 00:00:00'),
    PARTITION p202602 VALUES LESS THAN ('2026-03-01 00:00:00'),
    PARTITION p202603 VALUES LESS THAN ('2026-04-01 00:00:00'),
    PARTITION p202604 VALUES LESS THAN ('2026-05-01 00:00:00'),
    PARTITION p202605 VALUES LESS THAN ('2026-06-01 00:00:00'),
    PARTITION p202606 VALUES LESS THAN ('2026-07-01 00:00:00'),
    PARTITION p202607 VALUES LESS THAN ('2026-08-01 00:00:00'),
    PARTITION p202608 VALUES LESS THAN ('2026-09-01 00:00:00'),
    PARTITION p202609 VALUES LESS THAN ('2026-10-01 00:00:00'),
    PARTITION p202610 VALUES LESS THAN ('2026-11-01 00:00:00'),
    PARTITION p202611 VALUES LESS THAN ('2026-12-01 00:00:00'),
    PARTITION p202612 VALUES LESS THAN ('2027-01-01 00:00:00'),
    PARTITION p202701 VALUES LESS THAN ('2027-02-01 00:00:00'),
    PARTITION p202702 VALUES LESS THAN ('2027-03-01 00:00:00'),
    PARTITION p202703 VALUES LESS THAN ('2027-04-01 00:00:00'),
    PARTITION p202704 VALUES LESS THAN ('2027-05-01 00:00:00'),
    PARTITION p202705 VALUES LESS THAN ('2027-06-01 00:00:00'),
    PARTITION p202706 VALUES LESS THAN ('2027-07-01 00:00:00'),
    PARTITION p202707 VALUES LESS THAN ('2027-08-01 00:00:00'),
    PARTITION p202708 VALUES LESS THAN ('2027-09-01 00:00:00'),
    PARTITION p202709 VALUES LESS THAN ('2027-10-01 00:00:00'),
    PARTITION p202710 VALUES LESS THAN ('2027-11-01 00:00:00'),
    PARTITION p202711 VALUES LESS THAN ('2027-12-01 00:00:00'),
    PARTITION p202712 VALUES LESS THAN ('2028-01-01 00:00:00')
);

-- ---------------------------------------------------------------------
-- 表 32/55  iss_waiver  问题豁免（不分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE iss_waiver (
    id             BIGINT        NOT NULL COMMENT '雪花主键',
    waiver_no      VARCHAR(32)   NOT NULL COMMENT '豁免编号 W+yyyMMdd+4 位序号',
    issue_id       BIGINT        NOT NULL COMMENT '问题 ID',
    project_id     BIGINT        NOT NULL COMMENT '项目 ID',
    applicant_id   BIGINT        NOT NULL COMMENT '申请人',
    approver_id    BIGINT        NULL COMMENT '审批人',
    reason         VARCHAR(1024) NOT NULL COMMENT '豁免理由，不少于 20 字',
    fix_plan       VARCHAR(1024) NOT NULL COMMENT '计划修复说明',
    effective_from DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '生效时间',
    effective_to   DATETIME(3)   NOT NULL COMMENT '失效时间',
    status         VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED/EXPIRED/REVOKED',
    approve_remark VARCHAR(512)  NULL COMMENT '审批意见',
    created_by     BIGINT        NULL COMMENT '创建人用户 ID',
    created_at     DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by     BIGINT        NULL COMMENT '最后修改人用户 ID',
    updated_at     DATETIME(3)   NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted        TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_waiver_no (waiver_no, deleted),
    KEY idx_waiver_issue (issue_id, status),
    KEY idx_waiver_expire (status, effective_to)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='问题豁免表';

-- ---------------------------------------------------------------------
-- 表 33/55  iss_issue_comment  问题评论（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE iss_issue_comment (
    id          BIGINT      NOT NULL COMMENT '雪花主键',
    issue_id    BIGINT      NOT NULL COMMENT '问题 ID',
    project_id  BIGINT      NOT NULL COMMENT '项目 ID，冗余便于数据范围过滤',
    user_id     BIGINT      NOT NULL COMMENT '评论人用户 ID',
    parent_id   BIGINT      NULL COMMENT '父评论 ID，空为顶层评论',
    content     TEXT        NOT NULL COMMENT '评论内容，纯文本，最多 4000 字符',
    is_internal TINYINT(1)  NOT NULL DEFAULT 0 COMMENT '1 内部备注仅项目成员可见 0 公开',
    created_by  BIGINT      NULL COMMENT '创建人用户 ID',
    created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by  BIGINT      NULL COMMENT '最后修改人用户 ID',
    updated_at  DATETIME(3) NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted     TINYINT(1)  NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    KEY idx_comment_issue (issue_id, created_at),
    KEY idx_comment_user (user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='问题评论表';

-- ---------------------------------------------------------------------
-- 表 34/55  gate_config  门禁配置（不分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE gate_config (
    id                   BIGINT       NOT NULL COMMENT '雪花主键',
    name                 VARCHAR(64)  NOT NULL COMMENT '配置名称',
    project_id           BIGINT       NULL COMMENT '项目 ID，空为全局',
    block_critical       TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '存在严重级即阻断',
    block_high           TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '存在高危即阻断',
    enable_high_warn     TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '高危降级为告警',
    warn_medium          TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '中危输出告警',
    baseline_ignore      TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '基线问题不计入候选集',
    timeout_seconds      INTEGER      NOT NULL DEFAULT 300 COMMENT '门禁等待扫描完成的超时',
    max_new_critical     INTEGER      NOT NULL DEFAULT 0 COMMENT '允许新增严重级数量',
    max_new_high         INTEGER      NOT NULL DEFAULT 0 COMMENT '允许新增高危数量',
    duplicate_rate_limit DECIMAL(6,4) NULL COMMENT '重复率上限，超限输出告警',
    is_default           TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否全局默认',
    created_by           BIGINT       NULL COMMENT '创建人用户 ID',
    created_at           DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by           BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at           DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted              TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    default_flag         TINYINT(1)   GENERATED ALWAYS AS (if(is_default = 1 and deleted = 0, 1, null)) STORED COMMENT '默认配置唯一标记：is_default=1 且未删除时取 1，否则取 NULL（替代部分索引）',
    PRIMARY KEY (id),
    KEY idx_gate_project (project_id, is_default),
    UNIQUE KEY uk_gate_default_flag (default_flag)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='门禁配置表';

-- ---------------------------------------------------------------------
-- 表 35/55  gate_result  门禁判定结果（RANGE COLUMNS 月分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE gate_result (
    id             BIGINT      NOT NULL COMMENT '雪花主键',
    run_id         BIGINT      NOT NULL COMMENT '执行记录 ID',
    project_id     BIGINT      NOT NULL COMMENT '项目 ID',
    gate_config_id BIGINT      NOT NULL COMMENT '使用的门禁配置',
    result         VARCHAR(16) NOT NULL COMMENT 'PASS/BLOCK/WARN/NOT_READY',
    critical_cnt   INTEGER     NOT NULL DEFAULT 0 COMMENT '候选集严重级数量',
    high_cnt       INTEGER     NOT NULL DEFAULT 0 COMMENT '候选集高危数量',
    medium_cnt     INTEGER     NOT NULL DEFAULT 0 COMMENT '候选中危数量',
    low_cnt        INTEGER     NOT NULL DEFAULT 0 COMMENT '候选低危数量',
    new_cnt        INTEGER     NOT NULL DEFAULT 0 COMMENT '新增问题总数',
    waived_cnt     INTEGER     NOT NULL DEFAULT 0 COMMENT '被豁免排除的数量',
    duration_ms    INTEGER     NOT NULL DEFAULT 0 COMMENT '判定耗时',
    detail_json    JSON        NULL COMMENT '判定明细，含触发阻断的问题 ID 列表',
    created_by     BIGINT      NULL COMMENT '创建人用户 ID',
    created_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by     BIGINT      NULL COMMENT '最后修改人用户 ID',
    updated_at     DATETIME(3) NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted        TINYINT(1)  NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id, created_at),
    UNIQUE KEY uk_gate_result_run (run_id, created_at),
    KEY idx_gate_result_project (project_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='门禁判定结果表'
PARTITION BY RANGE COLUMNS(created_at) (
    PARTITION p202601 VALUES LESS THAN ('2026-02-01 00:00:00'),
    PARTITION p202602 VALUES LESS THAN ('2026-03-01 00:00:00'),
    PARTITION p202603 VALUES LESS THAN ('2026-04-01 00:00:00'),
    PARTITION p202604 VALUES LESS THAN ('2026-05-01 00:00:00'),
    PARTITION p202605 VALUES LESS THAN ('2026-06-01 00:00:00'),
    PARTITION p202606 VALUES LESS THAN ('2026-07-01 00:00:00'),
    PARTITION p202607 VALUES LESS THAN ('2026-08-01 00:00:00'),
    PARTITION p202608 VALUES LESS THAN ('2026-09-01 00:00:00'),
    PARTITION p202609 VALUES LESS THAN ('2026-10-01 00:00:00'),
    PARTITION p202610 VALUES LESS THAN ('2026-11-01 00:00:00'),
    PARTITION p202611 VALUES LESS THAN ('2026-12-01 00:00:00'),
    PARTITION p202612 VALUES LESS THAN ('2027-01-01 00:00:00'),
    PARTITION p202701 VALUES LESS THAN ('2027-02-01 00:00:00'),
    PARTITION p202702 VALUES LESS THAN ('2027-03-01 00:00:00'),
    PARTITION p202703 VALUES LESS THAN ('2027-04-01 00:00:00'),
    PARTITION p202704 VALUES LESS THAN ('2027-05-01 00:00:00'),
    PARTITION p202705 VALUES LESS THAN ('2027-06-01 00:00:00'),
    PARTITION p202706 VALUES LESS THAN ('2027-07-01 00:00:00'),
    PARTITION p202707 VALUES LESS THAN ('2027-08-01 00:00:00'),
    PARTITION p202708 VALUES LESS THAN ('2027-09-01 00:00:00'),
    PARTITION p202709 VALUES LESS THAN ('2027-10-01 00:00:00'),
    PARTITION p202710 VALUES LESS THAN ('2027-11-01 00:00:00'),
    PARTITION p202711 VALUES LESS THAN ('2027-12-01 00:00:00'),
    PARTITION p202712 VALUES LESS THAN ('2028-01-01 00:00:00')
);

-- ---------------------------------------------------------------------
-- 表 36/55  rpt_report  报表任务（不分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE rpt_report (
    id            BIGINT       NOT NULL COMMENT '雪花主键',
    report_no     VARCHAR(32)  NOT NULL COMMENT '报表编号 P+yyyMMdd+5 位序号',
    project_id    BIGINT       NULL COMMENT '项目 ID，空为跨项目报表',
    report_type   VARCHAR(24)  NOT NULL COMMENT 'INSPECTION/QUALITY/AUDIT',
    format        VARCHAR(8)   NOT NULL DEFAULT 'PDF' COMMENT 'PDF/XLSX',
    template_code VARCHAR(32)  NOT NULL COMMENT '模板编码',
    scope_json    JSON         NOT NULL COMMENT '范围快照：时间区间、项目、等级、规则集',
    status        VARCHAR(16)  NOT NULL DEFAULT 'QUEUED' COMMENT 'QUEUED/RUNNING/SUCCESS/FAILED/EXPIRED',
    progress      SMALLINT     NOT NULL DEFAULT 0 COMMENT '生成进度百分比',
    file_id       BIGINT       NULL COMMENT '关联 rpt_report_file',
    requested_by  BIGINT       NOT NULL COMMENT '发起人',
    started_at    DATETIME(3)  NULL COMMENT '开始时间',
    finished_at   DATETIME(3)  NULL COMMENT '完成时间',
    expire_at     DATETIME(3)  NULL COMMENT '文件过期时间，默认 30 天',
    error_msg     VARCHAR(512) NULL COMMENT '失败原因',
    created_by    BIGINT       NULL COMMENT '创建人用户 ID',
    created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by    BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at    DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted       TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_report_no (report_no, deleted),
    KEY idx_report_project (project_id, created_at),
    KEY idx_report_expire (status, expire_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='报表任务表';

-- ---------------------------------------------------------------------
-- 表 37/55  rpt_report_file  报表文件（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE rpt_report_file (
    id             BIGINT       NOT NULL COMMENT '雪花主键',
    report_id      BIGINT       NOT NULL COMMENT '报表任务 ID，引用 rpt_report',
    project_id     BIGINT       NULL COMMENT '项目 ID，空为跨项目报表',
    file_name      VARCHAR(256) NOT NULL COMMENT '文件名，含扩展名',
    format         VARCHAR(8)   NOT NULL COMMENT '文件格式 PDF/EXCEL/WORD',
    storage_path   VARCHAR(512) NOT NULL COMMENT '对象存储键或本地相对路径',
    file_size      BIGINT       NOT NULL DEFAULT 0 COMMENT '字节数',
    checksum       CHAR(64)     NOT NULL COMMENT '文件 SHA-256，下载前校验',
    row_count      INTEGER      NOT NULL DEFAULT 0 COMMENT '文件内问题条目数',
    download_count INTEGER      NOT NULL DEFAULT 0 COMMENT '下载次数',
    expire_at      DATETIME(3)  NULL COMMENT '下载链接有效期，默认生成后 24 小时',
    status         VARCHAR(16)  NOT NULL DEFAULT 'READY' COMMENT 'GENERATING/READY/EXPIRED/FAILED',
    created_by     BIGINT       NULL COMMENT '创建人用户 ID',
    created_at     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by     BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at     DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted        TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_report_file (report_id, format, deleted),
    KEY idx_report_file_expire (status, expire_at),
    KEY idx_report_file_project (project_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='报表文件表';

-- ---------------------------------------------------------------------
-- 表 38/55  rpt_project_daily  项目日聚合（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE rpt_project_daily (
    id             BIGINT       NOT NULL COMMENT '雪花主键',
    project_id     BIGINT       NOT NULL COMMENT '项目 ID',
    stat_date      DATE         NOT NULL COMMENT '统计日期，UTC 日',
    new_cnt        INT          NOT NULL DEFAULT 0 COMMENT '当日新增问题数',
    fixed_cnt      INT          NOT NULL DEFAULT 0 COMMENT '当日标记修复数',
    closed_cnt     INT          NOT NULL DEFAULT 0 COMMENT '当日关闭数',
    open_cnt       INT          NOT NULL DEFAULT 0 COMMENT '日终开放数',
    critical_cnt   INT          NOT NULL DEFAULT 0 COMMENT '开放问题中严重级数量',
    high_cnt       INT          NOT NULL DEFAULT 0 COMMENT '开放问题中高危数量',
    medium_cnt     INT          NOT NULL DEFAULT 0 COMMENT '开放问题中中危数量',
    low_cnt        INT          NOT NULL DEFAULT 0 COMMENT '开放问题中低危数量',
    info_cnt       INT          NOT NULL DEFAULT 0 COMMENT '开放问题中提示数量',
    scan_run_cnt   INT          NOT NULL DEFAULT 0 COMMENT '当日执行次数',
    gate_block_cnt INT          NOT NULL DEFAULT 0 COMMENT '当日阻断次数',
    duplicate_rate DECIMAL(6,4) NULL COMMENT '当日重复率加权值',
    avg_complexity DECIMAL(8,2) NULL COMMENT '当日平均环复杂度',
    created_by     BIGINT       NULL COMMENT '创建人用户 ID',
    created_at     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by     BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted        TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_daily_project_date (project_id, stat_date, deleted),
    KEY idx_daily_date (stat_date),
    KEY idx_daily_open (stat_date, open_cnt DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='项目日聚合表';

-- ---------------------------------------------------------------------
-- 表 39/55  int_token  集成访问令牌（不分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE int_token (
    id           BIGINT       NOT NULL COMMENT '雪花主键',
    project_id   BIGINT       NOT NULL COMMENT '所属项目',
    token_name   VARCHAR(64)  NOT NULL COMMENT '令牌名称，用于识别调用方',
    token_prefix VARCHAR(16)  NOT NULL COMMENT '令牌前 6 位，用于界面识别',
    token_hash   VARCHAR(64)  NOT NULL COMMENT '令牌 SHA-256 摘要',
    scopes       VARCHAR(256) NOT NULL COMMENT '授权范围，逗号分隔',
    rate_limit   INTEGER      NOT NULL DEFAULT 100 COMMENT '每秒请求上限',
    expire_at    DATETIME(3)  NULL COMMENT '过期时间，空为永久',
    last_used_at DATETIME(3)  NULL COMMENT '最近使用时间',
    status       SMALLINT     NOT NULL DEFAULT 1 COMMENT '1 有效 0 吊销',
    created_by   BIGINT       NULL COMMENT '创建人用户 ID',
    created_at   DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by   BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at   DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted      TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_token_hash (token_hash, deleted),
    KEY idx_token_project (project_id, status),
    KEY idx_token_expire (expire_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='集成访问令牌表';

-- ---------------------------------------------------------------------
-- 表 40/55  int_webhook_event  Webhook 事件（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE int_webhook_event (
    id             BIGINT       NOT NULL COMMENT '雪花主键',
    project_id     BIGINT       NOT NULL COMMENT '归属项目',
    repo_id        BIGINT       NULL COMMENT '仓库 ID，未匹配到仓库为空',
    provider       VARCHAR(16)  NOT NULL DEFAULT 'GENERIC' COMMENT '来源平台 GITHUB/GITLAB/GITEE/GENERIC',
    delivery_id    VARCHAR(64)  NULL COMMENT '远端投递 ID，用于幂等去重',
    event_type     VARCHAR(32)  NOT NULL COMMENT '事件类型 PUSH/MERGE_REQUEST/TAG_PUSH',
    ref_name       VARCHAR(256) NULL COMMENT '引用名，如 refs/heads/main',
    before_commit  VARCHAR(64)  NULL COMMENT '推送前 commit',
    after_commit   VARCHAR(64)  NULL COMMENT '推送后 commit',
    payload_json   JSON         NULL COMMENT '原始载荷快照，截断至 64 KB',
    signature_valid TINYINT(1)  NOT NULL DEFAULT 0 COMMENT '1 验签通过 0 未通过',
    process_status VARCHAR(16)  NOT NULL DEFAULT 'RECEIVED' COMMENT 'RECEIVED/IGNORED/TRIGGERED/FAILED',
    scan_run_id    BIGINT       NULL COMMENT '触发的执行记录 ID',
    error_msg      VARCHAR(512) NULL COMMENT '处理失败原因',
    received_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '接收时间',
    created_by     BIGINT       NULL COMMENT '创建人用户 ID',
    created_at     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by     BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at     DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted        TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    KEY idx_webhook_repo (repo_id, received_at),
    KEY idx_webhook_status (process_status, received_at),
    KEY idx_webhook_delivery (delivery_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Webhook 事件表';

-- ---------------------------------------------------------------------
-- 表 41/55  ntf_message  站内信（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE ntf_message (
    id           BIGINT        NOT NULL COMMENT '雪花主键',
    receiver_id  BIGINT        NOT NULL COMMENT '接收人用户 ID',
    project_id   BIGINT        NULL COMMENT '关联项目 ID',
    channel_id   BIGINT        NULL COMMENT '发送渠道 ID',
    channel_type VARCHAR(16)   NOT NULL DEFAULT 'INBOX' COMMENT '渠道类型枚举快照',
    title        VARCHAR(256)  NOT NULL COMMENT '消息标题',
    content      VARCHAR(2048) NOT NULL COMMENT '消息正文，纯文本或简易富文本',
    biz_type     VARCHAR(32)   NULL COMMENT '业务类型 ISSUE_ASSIGN/GATE_BLOCK/REPORT_READY',
    biz_id       BIGINT        NULL COMMENT '业务对象 ID',
    severity     VARCHAR(16)   NULL COMMENT '严重等级枚举快照',
    read_flag    TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '1 已读 0 未读',
    read_at      DATETIME(3)   NULL COMMENT '阅读时间',
    sent_at      DATETIME(3)   NULL COMMENT '发送时间',
    send_status  VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/SENT/FAILED',
    fail_reason  VARCHAR(512)  NULL COMMENT '发送失败原因',
    created_by   BIGINT        NULL COMMENT '创建人用户 ID',
    created_at   DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by   BIGINT        NULL COMMENT '最后修改人用户 ID',
    updated_at   DATETIME(3)   NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted      TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    KEY idx_msg_receiver (receiver_id, read_flag, created_at),
    KEY idx_msg_biz (biz_type, biz_id),
    KEY idx_msg_status (send_status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='站内信表';

-- ---------------------------------------------------------------------
-- 表 42/55  ntf_channel  通知渠道（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE ntf_channel (
    id            BIGINT       NOT NULL COMMENT '雪花主键',
    channel_code  VARCHAR(64)  NOT NULL COMMENT '渠道编码，如 NTF-INBOX',
    channel_name  VARCHAR(128) NOT NULL COMMENT '渠道名称',
    channel_type  VARCHAR(16)  NOT NULL COMMENT '渠道类型 INBOX/EMAIL/WEBHOOK/DINGTALK/WECHAT_WORK/FEISHU',
    project_id    BIGINT       NULL COMMENT '所属项目，空为全局可用',
    config_json   JSON         NULL COMMENT '连接配置，敏感值 AES-256-GCM 加密后存放',
    template_json JSON         NULL COMMENT '消息模板，含 subject/body/字段占位符',
    is_default    TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '1 该类型默认渠道',
    status        SMALLINT     NOT NULL DEFAULT 1 COMMENT '1 启用 0 停用',
    remark        VARCHAR(512) NULL COMMENT '备注',
    created_by    BIGINT       NULL COMMENT '创建人用户 ID',
    created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by    BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at    DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted       TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_channel_code (channel_code, deleted),
    KEY idx_channel_type (channel_type, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='通知渠道表';

-- ---------------------------------------------------------------------
-- 表 43/55  op_alert  运维告警（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE op_alert (
    id              BIGINT        NOT NULL COMMENT '雪花主键',
    alert_code      VARCHAR(64)   NOT NULL COMMENT '告警编码，如 QUEUE_BACKLOG、OPS-8002',
    alert_level     VARCHAR(16)   NOT NULL DEFAULT 'WARNING' COMMENT '告警级别 INFO/WARNING/CRITICAL',
    title           VARCHAR(256)  NOT NULL COMMENT '告警标题',
    content         VARCHAR(2048) NULL COMMENT '告警详情与处置建议',
    source          VARCHAR(32)   NOT NULL DEFAULT 'SYSTEM' COMMENT '来源 SYSTEM/QUEUE/ENGINE/STORAGE',
    object_type     VARCHAR(32)   NULL COMMENT '对象类型 ENGINE/RUN/QUEUE',
    object_id       VARCHAR(64)   NULL COMMENT '对象 ID',
    status          VARCHAR(16)   NOT NULL DEFAULT 'FIRING' COMMENT 'FIRING/ACKNOWLEDGED/RESOLVED',
    fired_at        DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '触发时间',
    acknowledged_by BIGINT        NULL COMMENT '确认人用户 ID',
    acknowledged_at DATETIME(3)   NULL COMMENT '确认时间',
    resolved_by     BIGINT        NULL COMMENT '解决人用户 ID',
    resolved_at     DATETIME(3)   NULL COMMENT '解决时间',
    resolve_remark  VARCHAR(512)  NULL COMMENT '处置说明',
    created_by      BIGINT        NULL COMMENT '创建人用户 ID',
    created_at      DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by      BIGINT        NULL COMMENT '最后修改人用户 ID',
    updated_at      DATETIME(3)   NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted         TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    KEY idx_alert_status (status, alert_level, fired_at),
    KEY idx_alert_code (alert_code, fired_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='运维告警表';

-- ---------------------------------------------------------------------
-- 表 44/55  op_diagnostic_pkg  诊断包（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE op_diagnostic_pkg (
    id            BIGINT       NOT NULL COMMENT '雪花主键',
    package_no    VARCHAR(32)  NOT NULL COMMENT '诊断包编号 D+yyyMMdd+5 位序号',
    file_name     VARCHAR(256) NOT NULL COMMENT '文件名',
    storage_path  VARCHAR(512) NULL COMMENT '对象存储键，生成中为空',
    file_size     BIGINT       NOT NULL DEFAULT 0 COMMENT '字节数',
    checksum      CHAR(64)     NULL COMMENT '诊断包 SHA-256',
    include_logs  TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '是否包含日志',
    include_config TINYINT(1)  NOT NULL DEFAULT 1 COMMENT '是否包含脱敏配置',
    status        VARCHAR(16)  NOT NULL DEFAULT 'GENERATING' COMMENT 'GENERATING/READY/FAILED/EXPIRED',
    requested_by  BIGINT       NULL COMMENT '发起人用户 ID',
    expire_at     DATETIME(3)  NULL COMMENT '下载有效期',
    error_msg     VARCHAR(512) NULL COMMENT '失败原因',
    created_by    BIGINT       NULL COMMENT '创建人用户 ID',
    created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by    BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at    DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted       TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_diag_package_no (package_no, deleted),
    KEY idx_diag_expire (status, expire_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='诊断包表';

-- ---------------------------------------------------------------------
-- 表 45/55  off_license  离线许可（不分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE off_license (
    id                 BIGINT       NOT NULL COMMENT '雪花主键',
    license_no         VARCHAR(64)  NOT NULL COMMENT '授权编号',
    customer           VARCHAR(128) NOT NULL COMMENT '授权客户名称',
    deploy_fingerprint VARCHAR(64)  NOT NULL COMMENT '部署指纹，与本机机器码匹配',
    edition            VARCHAR(16)  NOT NULL DEFAULT 'ENTERPRISE' COMMENT '授权版本 STANDARD/ENTERPRISE',
    max_repos          INTEGER      NOT NULL DEFAULT 50 COMMENT '仓库数上限',
    max_users          INTEGER      NOT NULL DEFAULT 200 COMMENT '用户数上限',
    max_engines        INTEGER      NOT NULL DEFAULT 8 COMMENT '并发引擎数上限',
    issued_at          DATETIME(3)  NOT NULL COMMENT '签发时间',
    expire_at          DATETIME(3)  NOT NULL COMMENT '到期时间',
    signature_alg      VARCHAR(16)  NOT NULL DEFAULT 'ECDSA-P256' COMMENT 'ECDSA-P256 或 SM2',
    file_hash          VARCHAR(64)  NOT NULL COMMENT '许可文件 SHA-256',
    status             VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/EXPIRED/REVOKED',
    grace_days         SMALLINT     NOT NULL DEFAULT 7 COMMENT '到期宽限天数',
    created_by         BIGINT       NULL COMMENT '创建人用户 ID',
    created_at         DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by         BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at         DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted            TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_off_license_no (license_no, deleted),
    KEY idx_license_status (status, expire_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='离线许可表';

-- ---------------------------------------------------------------------
-- 表 46/55  off_package  离线包（不分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE off_package (
    id            BIGINT       NOT NULL COMMENT '雪花主键',
    package_no    VARCHAR(48)  NOT NULL COMMENT '包编号，与 manifest 一致',
    package_type  VARCHAR(16)  NOT NULL COMMENT 'RULE/VULN/UPGRADE',
    file_name     VARCHAR(256) NOT NULL COMMENT '原始文件名',
    file_size     BIGINT       NOT NULL DEFAULT 0 COMMENT '字节数',
    version       VARCHAR(32)  NOT NULL COMMENT '包版本，语义化版本',
    signature_alg VARCHAR(16)  NOT NULL DEFAULT 'ECDSA-P256' COMMENT '签名算法',
    signature     TEXT         NOT NULL COMMENT 'Base64 签名值',
    manifest_json JSON         NOT NULL COMMENT '清单内容快照',
    item_count    INTEGER      NOT NULL DEFAULT 0 COMMENT '包含规则或漏洞条目数',
    status        VARCHAR(16)  NOT NULL DEFAULT 'IMPORTED' COMMENT 'IMPORTED/ACTIVE/ROLLED_BACK/FAILED',
    imported_by   BIGINT       NULL COMMENT '导入人',
    imported_at   DATETIME(3)  NULL COMMENT '导入时间',
    valid_until   DATETIME(3)  NULL COMMENT '有效期，空为长期',
    created_by    BIGINT       NULL COMMENT '创建人用户 ID',
    created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by    BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at    DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted       TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_off_package_no (package_no, deleted),
    KEY idx_package_type_status (package_type, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='离线包表';

-- ---------------------------------------------------------------------
-- 表 47/55  off_package_apply  离线包导入记录（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE off_package_apply (
    id             BIGINT        NOT NULL COMMENT '雪花主键',
    package_id     BIGINT        NOT NULL COMMENT '离线包 ID，引用 off_package',
    package_no     VARCHAR(48)   NOT NULL COMMENT '包编号冗余列',
    apply_type     VARCHAR(16)   NOT NULL COMMENT '操作类型 IMPORT/ACTIVATE/ROLLBACK',
    target_version VARCHAR(32)   NULL COMMENT '目标生效版本',
    before_version VARCHAR(32)   NULL COMMENT '操作前生效版本',
    status         VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/SUCCESS/FAILED',
    operator_id    BIGINT        NULL COMMENT '操作人用户 ID',
    applied_at     DATETIME(3)   NULL COMMENT '操作时间',
    result_msg     VARCHAR(1024) NULL COMMENT '执行结果或失败原因',
    created_by     BIGINT        NULL COMMENT '创建人用户 ID',
    created_at     DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by     BIGINT        NULL COMMENT '最后修改人用户 ID',
    updated_at     DATETIME(3)   NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted        TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    KEY idx_apply_package (package_id, apply_type),
    KEY idx_apply_status (status, applied_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='离线包导入记录表';

-- ---------------------------------------------------------------------
-- 表 48/55  onl_subscription  在线订阅（不分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE onl_subscription (
    id                BIGINT      NOT NULL COMMENT '雪花主键',
    tenant_id         BIGINT      NOT NULL COMMENT '租户 ID',
    product_code      VARCHAR(32) NOT NULL DEFAULT 'CODESENTRY' COMMENT '产品编码',
    edition           VARCHAR(16) NOT NULL DEFAULT 'ENTERPRISE' COMMENT '订阅版本',
    status            VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/GRACE/EXPIRED/SUSPENDED',
    start_at          DATETIME(3) NOT NULL COMMENT '订阅开始',
    end_at            DATETIME(3) NOT NULL COMMENT '订阅结束',
    last_heartbeat_at DATETIME(3) NULL COMMENT '最近心跳成功时间',
    grace_days        SMALLINT    NOT NULL DEFAULT 7 COMMENT '宽限天数',
    channel           VARCHAR(16) NOT NULL DEFAULT 'STABLE' COMMENT '更新通道 STABLE/BETA/GRAY',
    last_version      VARCHAR(32) NULL COMMENT '已生效的规则/漏洞库版本',
    auto_update       TINYINT(1)  NOT NULL DEFAULT 1 COMMENT '自动更新开关',
    seat_total        INTEGER     NOT NULL DEFAULT 200 COMMENT '授权席位数',
    seat_used         INTEGER     NOT NULL DEFAULT 0 COMMENT '已用席位',
    created_by        BIGINT      NULL COMMENT '创建人用户 ID',
    created_at        DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by        BIGINT      NULL COMMENT '最后修改人用户 ID',
    updated_at        DATETIME(3) NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted           TINYINT(1)  NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sub_tenant (tenant_id, product_code, deleted),
    KEY idx_sub_status (status, end_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='在线订阅表';

-- ---------------------------------------------------------------------
-- 表 49/55  onl_tenant  在线租户（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE onl_tenant (
    id            BIGINT       NOT NULL COMMENT '雪花主键',
    tenant_code   VARCHAR(64)  NOT NULL COMMENT '租户编码，全局唯一',
    tenant_name   VARCHAR(128) NOT NULL COMMENT '租户名称',
    contact_name  VARCHAR(64)  NULL COMMENT '联系人',
    contact_email VARCHAR(128) NULL COMMENT '联系邮箱',
    edition       VARCHAR(16)  NOT NULL DEFAULT 'ENTERPRISE' COMMENT '订阅版本 STANDARD/ENTERPRISE',
    status        VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/SUSPENDED/CLOSED',
    max_users     INTEGER      NOT NULL DEFAULT 200 COMMENT '用户数上限',
    expire_at     DATETIME(3)  NULL COMMENT '租户到期时间',
    remark        VARCHAR(512) NULL COMMENT '备注',
    created_by    BIGINT       NULL COMMENT '创建人用户 ID',
    created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by    BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at    DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted       TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_code (tenant_code, deleted),
    KEY idx_tenant_status (status, expire_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='在线租户表';

-- ---------------------------------------------------------------------
-- 表 50/55  onl_metering  在线计量（不分区，按用途设计）
-- ---------------------------------------------------------------------
CREATE TABLE onl_metering (
    id           BIGINT        NOT NULL COMMENT '雪花主键',
    tenant_id    BIGINT        NOT NULL COMMENT '租户 ID',
    stat_date    DATE          NOT NULL COMMENT '计量日期，UTC 日',
    metric_type  VARCHAR(32)   NOT NULL COMMENT '计量项 SCAN_RUN/USER_ACTIVE/REPO_COUNT/ISSUE_COUNT',
    metric_value DECIMAL(18,4) NOT NULL DEFAULT 0.0000 COMMENT '计量值',
    unit         VARCHAR(16)   NOT NULL DEFAULT 'COUNT' COMMENT '计量单位 COUNT/GB/MS',
    detail_json  JSON          NULL COMMENT '计量明细',
    created_by   BIGINT        NULL COMMENT '创建人用户 ID',
    created_at   DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by   BIGINT        NULL COMMENT '最后修改人用户 ID',
    updated_at   DATETIME(3)   NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted      TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_metering (tenant_id, stat_date, metric_type, deleted),
    KEY idx_metering_date (stat_date, metric_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='在线计量表';

-- ---------------------------------------------------------------------
-- 表 51/55  rpt_template  报表模板（不分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE rpt_template (
    id               BIGINT       NOT NULL COMMENT '雪花主键',
    template_code    VARCHAR(64)  NOT NULL COMMENT '模板编码，如 TPL-PATROL-WORD',
    template_name    VARCHAR(128) NOT NULL COMMENT '模板名称，界面展示',
    report_type      VARCHAR(16)  NOT NULL COMMENT '报表类型 PATROL/QUALITY/AUDIT',
    format           VARCHAR(8)   NOT NULL COMMENT '输出格式 PDF/EXCEL/WORD',
    template_version VARCHAR(16)  NOT NULL COMMENT '语义化版本，导出时固化到 rpt_report',
    storage_path     VARCHAR(512) NOT NULL COMMENT '对象存储键或本地相对路径',
    checksum         CHAR(64)     NOT NULL COMMENT '模板文件 SHA-256，加载时校验',
    status           VARCHAR(16)  NOT NULL DEFAULT 'DRAFT' COMMENT '状态 DRAFT/ACTIVE/RETIRED',
    remark           VARCHAR(512) NULL COMMENT '说明与变更摘要',
    created_by       BIGINT       NULL COMMENT '创建人用户 ID',
    created_at       DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by       BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at       DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted          TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_template (report_type, format, template_version, deleted),
    KEY idx_template_status (status, report_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='报表模板表';

-- ---------------------------------------------------------------------
-- 表 52/55  aud_result_event  结果审计事件（哈希链）（RANGE COLUMNS 月分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE aud_result_event (
    id          BIGINT       NOT NULL COMMENT '雪花主键，与 occurred_at 组成复合主键',
    seq_no      BIGINT       NOT NULL COMMENT '链内单调序号，按项目分段，Redis 原子递增分配',
    project_id  BIGINT       NOT NULL COMMENT '归属项目，哈希链的分段依据',
    run_id      BIGINT       NULL COMMENT '归属执行记录，非扫描类动作为空',
    issue_id    BIGINT       NOT NULL COMMENT '归属问题',
    action      VARCHAR(24)  NOT NULL COMMENT '审计动作，取值见 audit_action 枚举',
    actor_id    BIGINT       NOT NULL COMMENT '操作人用户 ID，系统动作为 0',
    actor_name  VARCHAR(64)  NOT NULL COMMENT '操作人名称快照，避免改名后历史失真',
    source      VARCHAR(16)  NOT NULL DEFAULT 'UI' COMMENT '事件来源 UI/API/JOB/IMPORT',
    before_json JSON         NULL COMMENT '变更前快照，创建类事件为空',
    after_json  JSON         NULL COMMENT '变更后快照，纯校验类事件为空',
    reason      VARCHAR(512) NULL COMMENT '操作理由，豁免、名单、误报必填',
    hash_prev   CHAR(64)     NOT NULL COMMENT '前序事件哈希，链首为 64 个 0',
    hash_cur    CHAR(64)     NOT NULL COMMENT '当前事件哈希，SHA-256 十六进制小写',
    occurred_at DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '事件发生时间，分区键',
    created_by  BIGINT       NULL COMMENT '创建人用户 ID',
    created_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by  BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at  DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted     TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id, occurred_at),
    UNIQUE KEY uk_aud_seq (project_id, seq_no, occurred_at),
    KEY idx_aud_issue (issue_id, occurred_at),
    KEY idx_aud_run (run_id),
    KEY idx_aud_actor (actor_id, occurred_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='结果审计事件表'
PARTITION BY RANGE COLUMNS(occurred_at) (
    PARTITION p202601 VALUES LESS THAN ('2026-02-01 00:00:00'),
    PARTITION p202602 VALUES LESS THAN ('2026-03-01 00:00:00'),
    PARTITION p202603 VALUES LESS THAN ('2026-04-01 00:00:00'),
    PARTITION p202604 VALUES LESS THAN ('2026-05-01 00:00:00'),
    PARTITION p202605 VALUES LESS THAN ('2026-06-01 00:00:00'),
    PARTITION p202606 VALUES LESS THAN ('2026-07-01 00:00:00'),
    PARTITION p202607 VALUES LESS THAN ('2026-08-01 00:00:00'),
    PARTITION p202608 VALUES LESS THAN ('2026-09-01 00:00:00'),
    PARTITION p202609 VALUES LESS THAN ('2026-10-01 00:00:00'),
    PARTITION p202610 VALUES LESS THAN ('2026-11-01 00:00:00'),
    PARTITION p202611 VALUES LESS THAN ('2026-12-01 00:00:00'),
    PARTITION p202612 VALUES LESS THAN ('2027-01-01 00:00:00'),
    PARTITION p202701 VALUES LESS THAN ('2027-02-01 00:00:00'),
    PARTITION p202702 VALUES LESS THAN ('2027-03-01 00:00:00'),
    PARTITION p202703 VALUES LESS THAN ('2027-04-01 00:00:00'),
    PARTITION p202704 VALUES LESS THAN ('2027-05-01 00:00:00'),
    PARTITION p202705 VALUES LESS THAN ('2027-06-01 00:00:00'),
    PARTITION p202706 VALUES LESS THAN ('2027-07-01 00:00:00'),
    PARTITION p202707 VALUES LESS THAN ('2027-08-01 00:00:00'),
    PARTITION p202708 VALUES LESS THAN ('2027-09-01 00:00:00'),
    PARTITION p202709 VALUES LESS THAN ('2027-10-01 00:00:00'),
    PARTITION p202710 VALUES LESS THAN ('2027-11-01 00:00:00'),
    PARTITION p202711 VALUES LESS THAN ('2027-12-01 00:00:00'),
    PARTITION p202712 VALUES LESS THAN ('2028-01-01 00:00:00')
);

-- ---------------------------------------------------------------------
-- 表 53/55  aud_export_log  审计材料导出（不分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE aud_export_log (
    id          BIGINT       NOT NULL COMMENT '雪花主键',
    export_no   VARCHAR(32)  NOT NULL COMMENT '导出编号 E+yyyMMdd+6 位序号',
    project_id  BIGINT       NOT NULL COMMENT '范围项目，跨项目导出为 0',
    run_id      BIGINT       NULL COMMENT '范围执行记录，按时间导出时为空',
    range_start DATETIME(3)  NOT NULL COMMENT '事件时间范围起',
    range_end   DATETIME(3)  NOT NULL COMMENT '事件时间范围止，跨度不超过 90 天',
    item_count  INTEGER      NOT NULL DEFAULT 0 COMMENT '证据包内事件条数',
    file_path   VARCHAR(512) NULL COMMENT '证据包对象存储键，生成中为空',
    file_size   BIGINT       NOT NULL DEFAULT 0 COMMENT '证据包字节数',
    checksum    CHAR(64)     NULL COMMENT '证据包 ZIP 的 SHA-256',
    tail_hash   CHAR(64)     NOT NULL COMMENT '范围内最后一条事件的 hash_cur，即链尾哈希',
    signature   VARCHAR(512) NOT NULL COMMENT '平台私钥对 manifest 的签名值，Base64',
    actor_id    BIGINT       NOT NULL COMMENT '导出人用户 ID',
    expire_at   DATETIME(3)  NOT NULL COMMENT '下载有效期，默认导出后 24 小时',
    created_by  BIGINT       NULL COMMENT '创建人用户 ID',
    created_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by  BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at  DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted     TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_export_no (export_no, deleted),
    KEY idx_export_project (project_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='审计材料导出表';

-- ---------------------------------------------------------------------
-- 表 54/55  res_exclusion  结果级黑白名单（不分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE res_exclusion (
    id             BIGINT       NOT NULL COMMENT '雪花主键',
    project_id     BIGINT       NOT NULL COMMENT '所属项目，名单不跨项目生效',
    exclusion_type VARCHAR(8)   NOT NULL COMMENT 'WHITE（抑制）/BLACK（保护）',
    scope          VARCHAR(16)  NOT NULL COMMENT '匹配范围 ISSUE/FINGERPRINT/FILE/RULE',
    target_ref     VARCHAR(512) NOT NULL COMMENT '目标值：问题 ID、指纹、路径或规则 ID',
    rule_id        VARCHAR(64)  NULL COMMENT '冗余规则列，按规则检索与统计',
    file_path      VARCHAR(512) NULL COMMENT '冗余路径列，按目录检索与报表标注',
    reason         VARCHAR(512) NOT NULL COMMENT '申请理由，必填且不少于 10 字符',
    valid_from     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '生效起时间',
    valid_to       DATETIME(3)  NOT NULL COMMENT '生效止时间，区间最长 365 天',
    status         VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/ACTIVE/EXPIRED/REVOKED',
    apply_by       BIGINT       NOT NULL COMMENT '申请人用户 ID',
    approve_by     BIGINT       NULL COMMENT '审批人，黑名单为规则管理员或系统管理员',
    approve_at     DATETIME(3)  NULL COMMENT '审批时间',
    hit_count      BIGINT       NOT NULL DEFAULT 0 COMMENT '累计抑制或保护命中次数，按日批量累加',
    created_by     BIGINT       NULL COMMENT '创建人用户 ID',
    created_at     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by     BIGINT       NULL COMMENT '最后修改人用户 ID',
    updated_at     DATETIME(3)  NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted        TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    KEY idx_res_excl (project_id, exclusion_type, status, valid_to),
    KEY idx_res_excl_target (target_ref(191))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='结果级黑白名单表';

-- ---------------------------------------------------------------------
-- 表 55/55  sys_user_pref  用户界面偏好（不分区，文档 3.3 字段级设计）
-- ---------------------------------------------------------------------
CREATE TABLE sys_user_pref (
    id          BIGINT      NOT NULL COMMENT '雪花主键',
    user_id     BIGINT      NOT NULL COMMENT '用户 ID，一名用户一行',
    theme_mode  VARCHAR(8)  NOT NULL DEFAULT 'LIGHT' COMMENT '主题模式 LIGHT/DARK/AUTO',
    theme_color VARCHAR(16) NOT NULL DEFAULT 'BLUE' COMMENT '主题色 BLUE/CYAN/INDIGO/GREEN/PURPLE/ORANGE',
    timezone    VARCHAR(64) NOT NULL DEFAULT 'Asia/Shanghai' COMMENT 'IANA 时区，决定顶栏时间与列表时间展示',
    show_clock  TINYINT(1)  NOT NULL DEFAULT 1 COMMENT '是否显示顶栏系统时间',
    page_size   INTEGER     NOT NULL DEFAULT 20 COMMENT '列表默认页大小，取值 10/20/50/100',
    language    VARCHAR(8)  NOT NULL DEFAULT 'zh_CN' COMMENT '界面语言',
    created_by  BIGINT      NULL COMMENT '创建人用户 ID',
    created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，UTC',
    updated_by  BIGINT      NULL COMMENT '最后修改人用户 ID',
    updated_at  DATETIME(3) NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后修改时间，UTC，更新时自动刷新',
    deleted     TINYINT(1)  NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常 1 删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_pref_user (user_id, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户界面偏好表';

-- 恢复外键检查
SET FOREIGN_KEY_CHECKS = 1;
