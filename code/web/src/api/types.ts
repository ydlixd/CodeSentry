/**
 * CodeSentry 前端 API 类型定义。
 *
 * 后端统一响应为 { code, message, data, traceId }，code === '0' 表示成功；
 * 分页统一为 { total, page, size, items }。ID 为雪花 Long，前端按 number | string
 * 兼容处理（后端若以字符串序列化可避免 JS 精度丢失）。
 */

export type Id = number | string;

export type Severity = 'CRITICAL' | 'HIGH' | 'MEDIUM' | 'LOW' | 'INFO';
export type IssueStatus = 'OPEN' | 'FIXED' | 'CLOSED' | 'REOPENED' | 'FALSE_POSITIVE' | 'WAIVED';
export type RunStatus = 'QUEUED' | 'RUNNING' | 'SUCCESS' | 'FAILED' | 'TIMEOUT' | 'CANCELED';
export type TriggerType = 'MANUAL' | 'COMMIT' | 'SCHEDULE' | 'PIPELINE';
export type ScanScope = 'INCREMENTAL' | 'FULL';
export type GateResultValue = 'PASS' | 'BLOCK' | 'WARN' | 'NOT_READY';
export type Category = 'STYLE' | 'QUALITY' | 'SECURITY' | 'DEPEND' | 'SECRET';
export type Language =
  | 'JAVA'
  | 'JAVASCRIPT'
  | 'TYPESCRIPT'
  | 'PYTHON'
  | 'GO'
  | 'CPP'
  | 'SQL'
  | 'SHELL'
  | 'OTHER';
export type ReportType = 'PATROL' | 'QUALITY' | 'AUDIT';
export type ReportFormat = 'PDF' | 'EXCEL' | 'WORD';
export type ReportStatus = 'QUEUED' | 'RUNNING' | 'SUCCESS' | 'FAILED' | 'EXPIRED' | string;
export type ExclusionType = 'WHITE' | 'BLACK';
export type ExclusionScope = 'ISSUE' | 'FINGERPRINT' | 'FILE' | 'RULE';
export type ExclusionStatus = 'PENDING' | 'ACTIVE' | 'EXPIRED' | 'REVOKED';
export type ThemeMode = 'LIGHT' | 'DARK' | 'AUTO';
export type ThemeColor = 'BLUE' | 'CYAN' | 'INDIGO' | 'GREEN' | 'PURPLE' | 'ORANGE';

export interface ApiResponse<T> {
  code: string;
  message: string;
  data: T;
  traceId?: string;
}

export interface PageResult<T> {
  total: number;
  page: number;
  size: number;
  items: T[];
}

export interface PageQuery {
  page?: number;
  size?: number;
  keyword?: string;
}

export type QueryValue = string | number | boolean | undefined | null;
export type QueryParams = Record<string, QueryValue>;

export interface AuthTokens {
  accessToken: string;
  refreshToken: string;
  tokenType?: string;
  expiresIn?: number;
}

export interface LoginRequest {
  username: string;
  password: string;
  rememberMe?: boolean;
}

export interface LoginResult extends AuthTokens {
  user?: User;
}

export interface Role {
  id?: Id;
  code: string;
  name: string;
  description?: string;
  roleCode?: string;
  roleDesc?: string;
  dataScope?: string;
  permissions?: string;
}

export interface User {
  id: Id;
  username: string;
  displayName: string;
  email?: string;
  phone?: string;
  orgId?: Id;
  orgName?: string;
  source?: string;
  status?: number | string;
  roles?: Role[];
  roleCodes?: string[];
  roleNames?: string[];
  timezone?: string;
  lastLoginAt?: string;
  createdAt?: string;
}

export interface UserPreference {
  id?: Id;
  userId?: Id;
  themeMode: ThemeMode;
  themeColor: ThemeColor;
  timezone: string;
  showClock: number | boolean;
  pageSize: number;
  language?: string;
}

export interface Project {
  id: Id;
  projectKey: string;
  name: string;
  description?: string;
  orgId?: Id;
  orgName?: string;
  businessLine?: string;
  ownerId?: Id;
  ownerName?: string;
  ruleSetId?: Id;
  ruleSetName?: string;
  gateConfigId?: Id;
  languageScope?: string;
  status?: number | string;
  riskLevel?: Severity;
  gateResult?: GateResultValue;
  baselineRunId?: Id;
  memberCount?: number;
  repoCount?: number;
  openIssueCount?: number;
  totalIssueCount?: number;
  createdAt?: string;
  updatedAt?: string;
}

export interface ProjectPayload {
  projectKey: string;
  name: string;
  description?: string;
  orgId?: Id;
  ownerId?: Id;
  ruleSetId?: Id;
  gateConfigId?: Id;
  languageScope?: string;
  status?: number;
}

export interface ProjectMember {
  id?: Id;
  userId: Id;
  username?: string;
  displayName: string;
  roleCode?: string;
  roleName?: string;
  orgName?: string;
  joinedAt?: string;
  email?: string;
}

export interface Repo {
  id: Id;
  projectId: Id;
  projectName?: string;
  name: string;
  repoUrl: string;
  protocol?: 'HTTPS' | 'SSH' | string;
  defaultBranch?: string;
  branchPattern?: string;
  credentialId?: Id;
  language?: Language;
  provider?: string;
  syncStatus?: string;
  branchCount?: number;
  lastSyncAt?: string;
  lastSyncError?: string;
  autoScan?: number;
  status?: number | string;
  createdAt?: string;
  updatedAt?: string;
}

export interface RepoPayload {
  projectId: Id;
  name: string;
  repoUrl: string;
  protocol?: string;
  defaultBranch?: string;
  branchPattern?: string;
  credentialId?: Id;
  language?: Language;
  autoScan?: number;
  username?: string;
  password?: string;
  privateKey?: string;
}

export interface RepoTestRequest {
  projectId: Id;
  repoUrl: string;
  protocol?: string;
  credentialId?: Id;
  username?: string;
  password?: string;
  privateKey?: string;
  defaultBranch?: string;
  branchPattern?: string;
}

export interface RepoTestCheck {
  name: string;
  passed: boolean;
  message?: string;
}

export interface RepoTestResult {
  ok: boolean;
  message?: string;
  /** 实际探测到的协议：LOCAL / SSH / HTTPS */
  protocol?: string;
  latencyMs?: number;
  defaultBranch?: string;
  branchCount?: number;
  languages?: string[];
  checks?: RepoTestCheck[];
}

export interface Branch {
  name: string;
  commit?: string;
  lastCommitAt?: string;
  isDefault?: boolean;
  protected?: boolean;
}

export interface ScanTask {
  id: Id;
  taskNo: string;
  projectId: Id;
  projectName?: string;
  repoId: Id;
  repoName?: string;
  name: string;
  branch: string;
  scanScope: ScanScope;
  triggerType: TriggerType;
  cronExpr?: string;
  ruleSetId?: Id;
  ruleSetName?: string;
  gateConfigId?: Id;
  pathInclude?: string;
  pathExclude?: string;
  timeoutSeconds?: number;
  priority?: number;
  enabled?: number | boolean;
  latestRunId?: Id;
  latestRunStatus?: RunStatus;
  latestRunAt?: string;
  ownerName?: string;
  createdAt?: string;
  updatedAt?: string;
}

export interface ScanTaskPayload {
  projectId: Id;
  repoId: Id;
  name: string;
  branch: string;
  scanScope: ScanScope;
  triggerType: TriggerType;
  cronExpr?: string;
  ruleSetId?: Id;
  gateConfigId?: Id;
  pathInclude?: string;
  pathExclude?: string;
  timeoutSeconds?: number;
  priority?: number;
  enabled?: boolean;
}

export interface RunLog {
  time: string;
  level: 'INFO' | 'WARN' | 'ERROR' | 'DEBUG' | string;
  message: string;
}

export interface EngineTime {
  name: string;
  seconds: number;
}

export interface ScanRun {
  id: Id;
  runNo: string;
  taskId?: Id;
  taskName?: string;
  projectId: Id;
  projectName?: string;
  repoId?: Id;
  repoName?: string;
  branch: string;
  baseCommit?: string;
  headCommit?: string;
  scanScope: ScanScope;
  triggerType: TriggerType;
  status: RunStatus;
  stage?: string;
  queuedAt?: string;
  startedAt?: string;
  finishedAt?: string;
  durationMs?: number;
  fileTotal?: number;
  fileScanned?: number;
  issueTotal?: number;
  newIssueTotal?: number;
  gateResult?: GateResultValue;
  failReason?: string;
  ruleSnapshotHash?: string;
  ruleSetName?: string;
  creatorName?: string;
  coverage?: number;
  severityCounts?: Partial<Record<Severity, number>>;
  /** 本次执行按状态的问题数 */
  statusCounts?: Record<string, number>;
  engineTimes?: EngineTime[];
  logs?: RunLog[];
  /** 执行类型：FIRST 首扫 / RERUN 重跑 */
  runType?: 'FIRST' | 'RERUN' | string;
  createdAt?: string;
  updatedAt?: string;
}

export interface RunStage {
  id?: Id;
  runId?: Id;
  projectId?: Id;
  stageCode: string;
  stageName: string;
  seqNo: number;
  status: string;
  progress?: number;
  startedAt?: string;
  finishedAt?: string;
  costMs?: number;
  detailJson?: string;
  errorMsg?: string;
}

export interface RunFile {
  id?: Id;
  runId?: Id;
  filePath: string;
  language?: Language;
  lineCount?: number;
  issueCount?: number;
  sizeBytes?: number;
  /** 报表覆盖的问题条数（后端 rowCount） */
  rowCount?: number;
  scanned?: boolean;
  status?: string;
}

export interface Waiver {
  id: Id;
  issueId?: Id;
  active?: boolean;
  applicantName?: string;
  approverName?: string;
  reason?: string;
  planFixAt?: string;
  expireAt?: string;
  remainingDays?: number;
}

export interface Issue {
  id: Id;
  issueNo: string;
  fingerprint: string;
  occurrenceHash?: string;
  runId?: Id;
  lastRunId?: Id;
  projectId: Id;
  projectName?: string;
  repoId?: Id;
  repoName?: string;
  ruleId: string;
  ruleName: string;
  severity: Severity;
  category: Category;
  language: Language;
  filePath: string;
  lineStart: number;
  lineEnd?: number;
  codeSnippet?: string;
  /** 污点数据流轨迹（Semgrep dataflow_traces JSON，可能为空）。 */
  dataflowJson?: string | null;
  /** 命中行抽取的数据流符号，逗号分隔，用于增量扫描反向关联。 */
  dataflowSymbols?: string | null;
  isBaseline?: number | boolean;
  status: IssueStatus;
  assigneeId?: Id;
  assigneeName?: string;
  waiverId?: Id;
  waiver?: Waiver | null;
  firstFoundAt: string;
  lastFoundAt?: string;
  retestCount?: number;
  createdAt?: string;
  updatedAt?: string;
  runNo?: string;
  branch?: string;
  headCommit?: string;
}

export interface IssueEvent {
  id: Id;
  issueId: Id;
  eventType: string;
  fromStatus?: string;
  toStatus?: string;
  operatorId?: Id;
  operatorName?: string;
  remark?: string;
  payloadJson?: string;
  createdAt: string;
}

export interface IssueQuery extends PageQuery {
  severity?: string;
  status?: string;
  ruleId?: string;
  language?: string;
  assigneeId?: Id;
  projectId?: Id;
  runId?: Id;
  dateFrom?: string;
  dateTo?: string;
  sortBy?: string;
  sortOrder?: 'asc' | 'desc';
}

export interface IssueAssignPayload {
  assigneeId: Id;
  remark?: string;
}

export interface IssueActionPayload {
  remark?: string;
  reason?: string;
  /** 豁免天数（1-365），后端 WaiveRequest.days */
  days?: number;
  /** 计划修复说明，后端 WaiveRequest.fixPlan */
  fixPlan?: string;
  planFixAt?: string;
  expireDays?: number;
  expireAt?: string;
}

export type IssueBatchAction = 'ASSIGN' | 'FALSE_POSITIVE' | 'FIX' | 'CLOSE' | 'WAIVE';

export interface IssueBatchPayload {
  action: IssueBatchAction;
  ids: Id[];
  assigneeId?: Id;
  reason?: string;
  remark?: string;
}

export interface IssueExportPayload {
  format: ReportFormat;
  scope: 'filtered' | 'all';
  fields: string[];
  filters?: Record<string, QueryValue>;
  issueIds?: Id[];
}

export interface GateConfig {
  id?: Id;
  name?: string;
  projectId?: Id | null;
  blockCritical?: number;
  blockHigh?: number;
  enableHighWarn?: number;
  warnMedium?: number;
  baselineIgnore?: number;
  timeoutSeconds?: number;
  maxNewCritical?: number;
  maxNewHigh?: number;
  duplicateRateLimit?: number;
  isDefault?: number;
}

export interface GateConfigPayload {
  name?: string;
  projectId?: Id | null;
  blockCritical: number;
  blockHigh: number;
  enableHighWarn: number;
  warnMedium: number;
  baselineIgnore: number;
  timeoutSeconds: number;
  maxNewCritical?: number;
  maxNewHigh?: number;
  duplicateRateLimit?: number;
}

export interface GateResult {
  id?: Id;
  runId?: Id;
  runNo?: string;
  projectId?: Id;
  projectName?: string;
  gateConfigId?: Id;
  result: GateResultValue;
  criticalCnt?: number;
  highCnt?: number;
  mediumCnt?: number;
  lowCnt?: number;
  newCnt?: number;
  waivedCnt?: number;
  durationMs?: number;
  detailJson?: string;
  branch?: string;
  headCommit?: string;
  env?: string;
  candidateCnt?: number;
  blockingIssues?: Issue[];
  reason?: string;
  createdAt?: string;
}

export interface GateEvaluatePayload {
  projectId: Id;
  branch: string;
  commit: string;
  env?: string;
}

export interface GateResultQuery extends PageQuery {
  projectId?: Id;
  result?: string;
  dateFrom?: string;
  dateTo?: string;
}

export interface Rule {
  id: Id;
  ruleId?: string;
  name: string;
  engineCode?: string;
  language: Language;
  category: Category;
  severity: Severity;
  cweId?: string;
  description?: string;
  remediation?: string;
  patternJson?: string;
  paramSchema?: string;
  defaultParams?: string;
  packId?: Id;
  builtin?: number;
  status?: number;
  version?: number;
  hits?: number;
  fpRate?: number;
  updatedAt?: string;
}

export interface RulePayload {
  /** 检测维度多选；与 category 同时存在时优先后端 categories */
  categories?: Category[];
  ruleId?: string;
  name: string;
  language: Language;
  category: Category;
  severity: Severity;
  engineCode?: string;
  cweId?: string;
  description?: string;
  remediation?: string;
  patternJson?: string;
  defaultParams?: string;
}

export interface RuleSet {
  id: Id;
  name: string;
  /** 规则集编码，如 RS-INDUSTRY-FIN；用于区分系统预置与项目自定义 */
  code?: string;
  /** 归属范围：SYSTEM 系统预置 / PROJECT 项目自定义 */
  scope?: string;
  description?: string;
  version?: string;
  builtin?: number;
  ruleCount?: number;
  ownerName?: string;
  rules?: Rule[];
  createdAt?: string;
  updatedAt?: string;
}

export interface RuleQuery extends PageQuery {
  language?: string;
  category?: string;
  severity?: string;
  status?: number;
}

export interface RuleExclusion {
  id: Id;
  type: ExclusionType;
  scope: ExclusionScope;
  value: string;
  reason: string;
  projectId?: Id;
  expireAt?: string;
  status: string;
  creatorName?: string;
  createdAt?: string;
}

export interface RuleExclusionPayload {
  type: ExclusionType;
  scope: ExclusionScope;
  value: string;
  reason: string;
  projectId?: Id;
  expireAt?: string;
}

export interface TrendPoint {
  date: string;
  newCount: number;
  fixedCount: number;
  legacyCount: number;
}

export interface TrendSeries {
  key: string;
  name: string;
  color?: string;
  values: number[];
}

export interface DashboardTrend {
  labels: string[];
  series: TrendSeries[];
  /** 趋势覆盖天数；后端 daily 接口返回 30，旧 trend 接口缺省按 14 天展示。 */
  rangeDays?: number;
}

export interface DashboardOverview {
  total: number;
  openCount: number;
  weekNew: number;
  prevWeekNew?: number;
  blockCount: number;
  successRate: number;
  runningTasks: number;
  queuedTasks?: number;
  finishedTasks?: number;
  successTasks?: number;
  taskTotal?: number;
  projectTotal: number;
  repoTotal: number;
  severity?: Partial<Record<Severity, number>>;
  status?: Partial<Record<IssueStatus, number>>;
  avgFixDays?: number;
  firstPassRate?: number;
}

export interface DashboardOwner {
  ownerId: Id;
  ownerName: string;
  total: number;
  open: number;
  critical: number;
  high: number;
  medium: number;
  low: number;
  info: number;
}

export interface TopRule {
  ruleId: string;
  ruleName: string;
  severity: Severity;
  language?: Language;
  hits: number;
  fpRate?: number;
}

export interface Report {
  id: Id;
  reportNo: string;
  projectId?: Id;
  projectName?: string;
  reportType: ReportType;
  format: ReportFormat;
  templateCode?: string;
  scopeJson?: string;
  status: ReportStatus;
  progress?: number;
  fileId?: Id;
  requestedBy?: Id;
  requesterName?: string;
  startedAt?: string;
  finishedAt?: string;
  expireAt?: string;
  errorMsg?: string;
  createdAt?: string;
  name?: string;
  sizeBytes?: number;
  /** 报表覆盖的问题条数（后端 rowCount） */
  rowCount?: number;
  fileName?: string;
  pages?: number;
  rangeStart?: string;
  rangeEnd?: string;
}

export interface ReportPayload {
  reportType: ReportType;
  projectId?: Id | null;
  format: ReportFormat;
  rangeStart: string;
  rangeEnd: string;
  templateCode?: string;
}

export interface ReportTemplate {
  code: string;
  name: string;
  reportType: ReportType;
  format: ReportFormat;
  version?: string;
  description?: string;
}

export interface ReportQuery extends PageQuery {
  reportType?: string;
  format?: string;
  status?: string;
  projectId?: Id;
}

export interface AuditEvent {
  id: Id;
  seqNo: number;
  projectId: Id;
  projectName?: string;
  runId?: Id;
  issueId?: Id;
  issueNo?: string;
  issueTitle?: string;
  action: string;
  actorId?: Id;
  actorName: string;
  source: string;
  beforeJson?: string;
  afterJson?: string;
  reason?: string;
  hashPrev: string;
  hashCur: string;
  occurredAt: string;
}

export interface AuditQuery extends PageQuery {
  projectId?: Id;
  runId?: Id;
  issueId?: Id;
  action?: string;
  actor?: string;
  dateFrom?: string;
  dateTo?: string;
}

export interface AuditTimeline {
  issueId: Id;
  issueNo?: string;
  issueTitle?: string;
  severity?: Severity;
  status?: IssueStatus;
  events: AuditEvent[];
  chainValid?: boolean;
  tailHash?: string;
  message?: string;
}

export interface AuditExportPayload {
  projectId?: Id | null;
  rangeStart: string;
  rangeEnd: string;
}

export interface AuditPack {
  id: Id;
  projectId?: Id;
  projectName?: string;
  rangeStart?: string;
  rangeEnd?: string;
  itemCount?: number;
  fileCount?: number;
  sizeBytes?: number;
  /** 报表覆盖的问题条数（后端 rowCount） */
  rowCount?: number;
  tailHash?: string;
  status?: string;
  verified?: boolean;
  createdAt?: string;
  expireAt?: string;
  downloadUrl?: string;
  message?: string;
}

export interface ResultExclusion {
  id: Id;
  projectId: Id;
  projectName?: string;
  exclusionType: ExclusionType;
  scope: ExclusionScope;
  targetRef: string;
  ruleId?: string;
  filePath?: string;
  reason: string;
  validFrom: string;
  validTo: string;
  status: ExclusionStatus;
  applyBy?: Id;
  applyByName?: string;
  approveBy?: Id;
  approveByName?: string;
  approveAt?: string;
  hitCount?: number;
  createdAt?: string;
  updatedAt?: string;
}

export interface ResultExclusionPayload {
  projectId: Id | null;
  exclusionType: ExclusionType;
  scope: ExclusionScope;
  targetRef: string;
  ruleId?: string;
  reason: string;
  validFrom: string;
  validTo: string;
}

export interface ResultExclusionQuery extends PageQuery {
  exclusionType?: ExclusionType;
  status?: string;
  projectId?: Id;
}

export interface Notification {
  id: Id;
  projectId?: Id;
  channelType?: string;
  title: string;
  content?: string;
  /** 业务类型编码：SCAN_DONE / REPORT_READY / GATE / ISSUE 等 */
  bizType?: string;
  bizId?: Id;
  /** 业务类型中文名，由后端下发 */
  bizLabel?: string;
  /** 后端按业务类型生成的前端跳转地址 */
  link?: string;
  severity?: string;
  /** 0 未读 / 1 已读 */
  readFlag?: number;
  readAt?: string;
  sentAt?: string;
  sendStatus?: string;
  /** 兼容旧字段 */
  type?: string;
  read?: boolean;
  createdAt?: string;
}

export interface OpsQueue {
  waiting: number;
  running: number;
  concurrency: number;
  capacity?: number;
  avgWaitSeconds?: number;
  failed24h?: number;
}

export interface OpsEngine {
  name: string;
  version: string;
  status: string;
  running?: number;
  avgSeconds?: number;
  languages?: string;
  host?: string;
}

export interface OpsResource {
  name: string;
  usage: number;
  detail?: string;
  level?: string;
}

export interface UserQuery extends PageQuery {
  status?: number | string;
}

export interface CreateUserPayload {
  username: string;
  displayName: string;
  password?: string;
  email?: string;
  phone?: string;
  orgId?: Id;
  roleCodes?: string[];
}

export interface TimelineItem {
  title: string;
  actor?: string;
  time?: string;
  description?: string;
  tag?: string;
}

/* ---------- 离线包与许可 ---------- */

export type OfflineLicenseStatus = 'UNLICENSED' | 'ACTIVE' | 'EXPIRED';
export type OfflinePackageType = 'RULE' | 'VULN';

/** 离线许可状态：字段均由 /offline/license 返回，前端不补造授权数据。 */
export interface OfflineLicense {
  status: OfflineLicenseStatus;
  subject?: string;
  repoLimit?: number;
  features?: string[];
  notBefore?: string;
  notAfter?: string;
  remainingDays?: number;
  fingerprint?: string;
  activatedAt?: string;
}

/** 离线包导入记录。 */
export interface OfflinePackage {
  id: Id;
  packageNo: string;
  packageType: OfflinePackageType | string;
  version: string;
  fileName: string;
  size?: number;
  sha256?: string;
  status?: string;
  importedAt?: string;
  /** 后端可能返回用户 ID（Long）或已解析的操作人名称；页面按原值展示。 */
  importedBy?: Id;
}

export interface OfflinePackageQuery extends PageQuery {
  packageType?: OfflinePackageType;
}

export interface OfflineActivatePayload {
  licenseText: string;
  signature: string;
}

export interface OfflineImportPayload {
  packageType: OfflinePackageType;
  fileName: string;
  version: string;
  contentBase64: string;
  sha256: string;
  signature: string;
}

/** 离线升级包（契约当前返回空数组，保留宽松字段以便后续扩展）。 */
export interface OfflineUpgrade {
  version?: string;
  packageType?: string;
  fileName?: string;
  size?: number;
  releasedAt?: string;
  notes?: string;
  [key: string]: unknown;
}
