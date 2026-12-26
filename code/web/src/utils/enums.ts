/** 枚举中文映射与展示色，取自后端 Enums 与共享设计基线。 */

export interface EnumOption {
  value: string;
  label: string;
  color?: string;
}

export const SEVERITY_OPTIONS: EnumOption[] = [
  { value: 'CRITICAL', label: '严重', color: '#F53F3F' },
  { value: 'HIGH', label: '高危', color: '#FF7D00' },
  { value: 'MEDIUM', label: '中危', color: '#FFB400' },
  { value: 'LOW', label: '低危', color: '#165DFF' },
  { value: 'INFO', label: '提示', color: '#86909C' }
];

export const ISSUE_STATUS_OPTIONS: EnumOption[] = [
  { value: 'OPEN', label: '待处理' },
  { value: 'FIXED', label: '已修复待复测' },
  { value: 'CLOSED', label: '已关闭' },
  { value: 'REOPENED', label: '复测未通过' },
  { value: 'FALSE_POSITIVE', label: '误报' },
  { value: 'WAIVED', label: '已豁免' }
];

export const RUN_STATUS_OPTIONS: EnumOption[] = [
  { value: 'QUEUED', label: '排队' },
  { value: 'RUNNING', label: '执行中' },
  { value: 'SUCCESS', label: '成功' },
  { value: 'FAILED', label: '失败' },
  { value: 'TIMEOUT', label: '超时' },
  { value: 'CANCELED', label: '已取消' }
];

export const TRIGGER_OPTIONS: EnumOption[] = [
  { value: 'MANUAL', label: '手动' },
  { value: 'COMMIT', label: '提交' },
  { value: 'SCHEDULE', label: '定时' },
  { value: 'PIPELINE', label: '流水线' }
];

export const SCOPE_OPTIONS: EnumOption[] = [
  { value: 'INCREMENTAL', label: '增量' },
  { value: 'FULL', label: '全量' }
];

export const GATE_OPTIONS: EnumOption[] = [
  { value: 'PASS', label: '通过' },
  { value: 'BLOCK', label: '阻断' },
  { value: 'WARN', label: '告警' },
  { value: 'NOT_READY', label: '未完成' }
];

export const CATEGORY_OPTIONS: EnumOption[] = [
  { value: 'STYLE', label: '编码规范' },
  { value: 'QUALITY', label: '代码质量' },
  { value: 'SECURITY', label: '安全漏洞' },
  { value: 'DEPEND', label: '依赖风险' },
  { value: 'SECRET', label: '密钥泄露' }
];

export const LANGUAGE_OPTIONS: EnumOption[] = [
  { value: 'JAVA', label: 'Java' },
  { value: 'JAVASCRIPT', label: 'JavaScript' },
  { value: 'TYPESCRIPT', label: 'TypeScript' },
  { value: 'PYTHON', label: 'Python' },
  { value: 'GO', label: 'Go' },
  { value: 'CPP', label: 'C/C++' },
  { value: 'SQL', label: 'SQL' },
  { value: 'SHELL', label: 'Shell' },
  { value: 'OTHER', label: '其他' }
];

export const REPORT_TYPE_OPTIONS: EnumOption[] = [
  { value: 'PATROL', label: '巡检报告' },
  { value: 'QUALITY', label: '质量报表' },
  { value: 'AUDIT', label: '审计报表' }
];

export const REPORT_FORMAT_OPTIONS: EnumOption[] = [
  { value: 'PDF', label: 'PDF' },
  { value: 'EXCEL', label: 'Excel' },
  { value: 'WORD', label: 'Word' }
];

export const EXCLUSION_SCOPE_OPTIONS: EnumOption[] = [
  { value: 'ISSUE', label: '单条问题' },
  { value: 'FINGERPRINT', label: '指纹' },
  { value: 'FILE', label: '文件 / 目录' },
  { value: 'RULE', label: '规则' }
];

export const EXCLUSION_STATUS_OPTIONS: EnumOption[] = [
  { value: 'PENDING', label: '待审批' },
  { value: 'ACTIVE', label: '生效' },
  { value: 'EXPIRED', label: '已过期' },
  { value: 'REVOKED', label: '已撤销' }
];

export const ROLE_OPTIONS: EnumOption[] = [
  { value: 'SYS_ADMIN', label: '系统管理员' },
  { value: 'RULE_ADMIN', label: '规则管理员' },
  { value: 'PROJECT_OWNER', label: '项目负责人' },
  { value: 'DEVELOPER', label: '研发人员' },
  { value: 'AUDITOR', label: '审计人员' }
];

export const AUDIT_ACTION_OPTIONS: EnumOption[] = [
  { value: 'ISSUE_CREATE', label: '扫描命中' },
  { value: 'ASSIGN', label: '指派责任人' },
  { value: 'FIX', label: '标记已修复' },
  { value: 'REOPEN', label: '复测未通过' },
  { value: 'CLOSE', label: '关闭问题' },
  { value: 'FALSE_POSITIVE', label: '标记误报' },
  { value: 'WAIVE', label: '豁免生效' },
  { value: 'EXCLUSION_APPLY', label: '新建名单' },
  { value: 'EXCLUSION_REVOKE', label: '撤销名单' },
  { value: 'EXPORT', label: '导出' },
  { value: 'SCAN_HIT', label: '扫描命中' },
  { value: 'ISSUE_ASSIGN', label: '指派责任人' },
  { value: 'ISSUE_FIX', label: '标记已修复' },
  { value: 'ISSUE_RETEST_PASS', label: '复测通过' },
  { value: 'ISSUE_REOPEN', label: '复测未通过' },
  { value: 'ISSUE_FALSE_POSITIVE', label: '标记误报' },
  { value: 'ISSUE_WAIVE', label: '豁免生效' },
  { value: 'EXCLUSION_CREATE', label: '新建名单' },
  { value: 'EXCLUSION_APPROVE', label: '名单审批' },
  { value: 'EXCLUSION_EXPIRE', label: '名单到期' },
  { value: 'REPORT_EXPORT', label: '导出报告' },
  { value: 'GATE_BLOCK', label: '门禁阻断' },
  { value: 'AUDIT_EXPORT', label: '导出证据包' },
  { value: 'CHAIN_VERIFY', label: '哈希链校验' }
];

function toMap(options: EnumOption[]): Record<string, EnumOption> {
  return options.reduce<Record<string, EnumOption>>((acc, item) => {
    acc[item.value] = item;
    return acc;
  }, {});
}

const SEVERITY_MAP = toMap(SEVERITY_OPTIONS);
const ISSUE_STATUS_MAP = toMap(ISSUE_STATUS_OPTIONS);
const RUN_STATUS_MAP = toMap(RUN_STATUS_OPTIONS);
const TRIGGER_MAP = toMap(TRIGGER_OPTIONS);
const SCOPE_MAP = toMap(SCOPE_OPTIONS);
const GATE_MAP = toMap(GATE_OPTIONS);
const CATEGORY_MAP = toMap(CATEGORY_OPTIONS);
const LANGUAGE_MAP = toMap(LANGUAGE_OPTIONS);
const REPORT_TYPE_MAP = toMap(REPORT_TYPE_OPTIONS);
const AUDIT_ACTION_MAP = toMap(AUDIT_ACTION_OPTIONS);

function labelOf(map: Record<string, EnumOption>, code: string | undefined, fallback = '—'): string {
  if (!code) {
    return fallback;
  }
  return map[code]?.label ?? code;
}

export const severityLabel = (code?: string): string => labelOf(SEVERITY_MAP, code);
export const severityColor = (code?: string): string => (code ? SEVERITY_MAP[code]?.color ?? '#86909C' : '#86909C');
export const issueStatusLabel = (code?: string): string => labelOf(ISSUE_STATUS_MAP, code);
export const runStatusLabel = (code?: string): string => labelOf(RUN_STATUS_MAP, code);
export const triggerLabel = (code?: string): string => labelOf(TRIGGER_MAP, code);
export const scopeLabel = (code?: string): string => labelOf(SCOPE_MAP, code);
export const gateLabel = (code?: string): string => labelOf(GATE_MAP, code);
/** 检测维度可能多值（逗号分隔），逐项翻译后以「/」连接。 */
export const categoryLabel = (code?: string): string => {
  if (!code) {
    return '—';
  }
  return code
    .split(',')
    .map((item) => item.trim())
    .filter(Boolean)
    .map((item) => labelOf(CATEGORY_MAP, item))
    .join(' / ');
};

/** 判断规则是否属于某维度（支持多值）。 */
export const hasCategory = (rule: { category?: string }, value: string): boolean =>
  (rule.category ?? '')
    .split(',')
    .map((item) => item.trim().toUpperCase())
    .includes(value.toUpperCase());
export const languageLabel = (code?: string): string => labelOf(LANGUAGE_MAP, code, '其他');
export const reportTypeLabel = (code?: string): string => {
  if (code === 'INSPECTION') {
    return '巡检报告';
  }
  return labelOf(REPORT_TYPE_MAP, code);
};
export const reportFormatLabel = (code?: string): string => {
  if (code === 'EXCEL' || code === 'XLSX') {
    return 'Excel';
  }
  if (code === 'WORD' || code === 'DOCX') {
    return 'Word';
  }
  return 'PDF';
};
export const auditActionLabel = (code?: string): string => labelOf(AUDIT_ACTION_MAP, code);
export const roleLabel = (code?: string): string => labelOf(toMap(ROLE_OPTIONS), code);
export const exclusionScopeLabel = (code?: string): string => labelOf(toMap(EXCLUSION_SCOPE_OPTIONS), code);
export const exclusionStatusLabel = (code?: string): string => labelOf(toMap(EXCLUSION_STATUS_OPTIONS), code);
