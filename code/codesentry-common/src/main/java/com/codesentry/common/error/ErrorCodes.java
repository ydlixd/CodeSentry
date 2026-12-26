package com.codesentry.common.error;

/**
 * 错误码常量。格式 CS-{域}-{4 位序号}，与《详细设计文档》4.5 节错误码总表保持一致。
 * 新增错误码时先在本类登记，再写入文档。
 */
public final class ErrorCodes {

    private ErrorCodes() {
    }

    // 通用
    public static final String SYS_PARAM_INVALID = "CS-SYS-1001";
    public static final String SYS_NOT_FOUND = "CS-SYS-1002";
    public static final String SYS_INTERNAL = "CS-SYS-1003";
    public static final String SYS_UNAUTHORIZED = "CS-SYS-1004";
    public static final String SYS_FORBIDDEN = "CS-SYS-1005";
    public static final String SYS_IDEMPOTENT_CONFLICT = "CS-SYS-1006";

    // 权限与组织
    public static final String IAM_LOGIN_FAILED = "CS-IAM-1001";
    public static final String IAM_TOKEN_INVALID = "CS-IAM-1002";
    public static final String IAM_NO_PROJECT_ACCESS = "CS-IAM-1003";
    public static final String IAM_USER_DISABLED = "CS-IAM-1004";
    public static final String IAM_USER_EXISTS = "CS-IAM-1005";
    public static final String IAM_ROLE_INVALID = "CS-IAM-1006";
    public static final String IAM_PASSWORD_WEAK = "CS-IAM-1007";
    public static final String IAM_REFRESH_REUSED = "CS-IAM-1008";

    // 仓库接入
    public static final String ACC_REPO_UNREACHABLE = "CS-ACC-2001";
    public static final String ACC_REPO_DUPLICATED = "CS-ACC-2002";
    public static final String ACC_CREDENTIAL_INVALID = "CS-ACC-2003";
    public static final String ACC_BRANCH_NOT_FOUND = "CS-ACC-2004";
    public static final String ACC_SYNC_FAILED = "CS-ACC-2005";
    public static final String ACC_PROVIDER_UNSUPPORTED = "CS-ACC-2006";
    public static final String ACC_WEBHOOK_SIGNATURE = "CS-ACC-2007";
    public static final String ACC_REPO_IN_USE = "CS-ACC-2008";

    // 调度
    public static final String SCH_TASK_NOT_FOUND = "CS-SCH-3001";
    public static final String SCH_RUN_CONFLICT = "CS-SCH-3002";
    public static final String SCH_CONCURRENCY_LIMIT = "CS-SCH-3003";
    public static final String SCH_RUN_NOT_CANCELABLE = "CS-SCH-3004";
    public static final String SCH_CRON_INVALID = "CS-SCH-3005";
    public static final String SCH_SCOPE_INVALID = "CS-SCH-3006";

    // 检测
    public static final String DET_ENGINE_UNAVAILABLE = "CS-DET-4001";
    public static final String DET_SOURCE_UNAVAILABLE = "CS-DET-4002";
    public static final String DET_ENGINE_TIMEOUT = "CS-DET-4003";
    public static final String DET_ADAPTER_ERROR = "CS-DET-4004";
    public static final String DET_FILE_LIMIT = "CS-DET-4005";

    // 问题闭环
    public static final String ISS_ILLEGAL_TRANSITION = "CS-ISS-5002";
    public static final String ISS_ALREADY_CLOSED = "CS-ISS-5003";
    public static final String ISS_REASON_REQUIRED = "CS-ISS-5004";
    public static final String ISS_WAIVER_EXISTS = "CS-ISS-5005";
    public static final String ISS_WAIVER_EXPIRED = "CS-ISS-5006";
    public static final String ISS_PROTECTED_BY_BLACKLIST = "CS-ISS-5014";
    public static final String ISS_EXCLUSION_DUPLICATED = "CS-ISS-5016";

    // 规则
    public static final String RUL_NOT_FOUND = "CS-RUL-6001";
    public static final String RUL_PARAM_INVALID = "CS-RUL-6002";
    public static final String RUL_REGEX_INVALID = "CS-RUL-6003";
    public static final String RUL_PACK_SIGNATURE = "CS-RUL-6004";
    public static final String RUL_SET_LOCKED = "CS-RUL-6005";

    // 报表
    public static final String RPT_FORMAT_UNSUPPORTED = "CS-RPT-7009";
    public static final String RPT_TEMPLATE_MISSING = "CS-RPT-7010";
    public static final String RPT_FILE_EXPIRED = "CS-RPT-7011";
    public static final String RPT_GENERATE_FAILED = "CS-RPT-7012";

    // 运维
    public static final String OPS_DISK_LOW = "CS-OPS-8002";
    public static final String OPS_TASK_BUSY = "CS-OPS-8003";

    // 集成
    public static final String INT_TOKEN_INVALID = "CS-INT-9001";
    public static final String INT_QUOTA_EXCEEDED = "CS-INT-9002";

    // 离线版
    public static final String OFF_LICENSE_INVALID = "CS-OFF-1001";
    public static final String OFF_PACKAGE_INVALID = "CS-OFF-1002";
    public static final String OFF_VERSION_INCOMPATIBLE = "CS-OFF-1003";

    // 审计
    public static final String AUD_CHAIN_BROKEN = "CS-AUD-1201";
    public static final String AUD_EXPORT_NOT_FOUND = "CS-AUD-1202";
    public static final String AUD_RANGE_TOO_LARGE = "CS-AUD-1203";
    public static final String AUD_SIGNATURE_INVALID = "CS-AUD-1204";
    public static final String AUD_EXPORT_EXPIRED = "CS-AUD-1205";
}
