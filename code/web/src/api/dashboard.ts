import { request } from './http';
import type {
  DashboardOverview,
  DashboardOwner,
  DashboardTrend,
  Id,
  Language,
  Severity,
  TopRule,
  TrendSeries
} from './types';

interface RawTrendPoint {
  date?: string;
  newCount?: number;
  fixedCount?: number;
  leftover?: number;
}

interface RawOwner {
  ownerId?: Id;
  assigneeId?: Id;
  ownerName?: string;
  assigneeName?: string;
  total?: number;
  open?: number;
  critical?: number;
  high?: number;
  medium?: number;
  low?: number;
  info?: number;
}

interface RawTopRule {
  ruleId: string;
  ruleName: string;
  severity: Severity;
  language?: Language;
  hits?: number;
  count?: number;
  fpRate?: number;
}

interface RawDailyPoint {
  statDate?: string;
  total?: number;
  critical?: number;
  high?: number;
  medium?: number;
  low?: number;
  info?: number;
  open?: number;
  fixed?: number;
  closed?: number;
  newCount?: number;
}

/** 工作台概览 KPI：兼容后端仅返回 total/severity/status 的精简结构。 */
export async function getOverview(projectId?: Id): Promise<DashboardOverview> {
  const raw = await request<Partial<DashboardOverview>>({
    url: '/dashboard/overview',
    method: 'GET',
    params: projectId ? { projectId } : undefined
  });
  const status = raw.status ?? {};
  const openCount = raw.openCount ?? (status.OPEN ?? 0) + (status.REOPENED ?? 0);
  return {
    total: raw.total ?? 0,
    openCount,
    weekNew: raw.weekNew ?? 0,
    prevWeekNew: raw.prevWeekNew,
    blockCount: raw.blockCount ?? 0,
    successRate: raw.successRate ?? 0,
    runningTasks: raw.runningTasks ?? 0,
    queuedTasks: raw.queuedTasks,
    finishedTasks: raw.finishedTasks,
    successTasks: raw.successTasks,
    taskTotal: raw.taskTotal,
    projectTotal: raw.projectTotal ?? 0,
    repoTotal: raw.repoTotal ?? 0,
    severity: raw.severity,
    status,
    avgFixDays: raw.avgFixDays,
    firstPassRate: raw.firstPassRate
  };
}

/** 近 14 天问题趋势：后端返回日期点数组时转换为前端折线图所需的 labels/series。 */
export async function getTrend(): Promise<DashboardTrend> {
  const raw = await request<DashboardTrend | RawTrendPoint[]>({ url: '/dashboard/trend', method: 'GET' });
  if (Array.isArray(raw)) {
    const series: TrendSeries[] = [
      { key: 'new', name: '新增', color: '#165DFF', values: raw.map((item) => item.newCount ?? 0) },
      { key: 'fixed', name: '修复', color: '#36CFC9', values: raw.map((item) => item.fixedCount ?? 0) },
      { key: 'legacy', name: '遗留', color: '#FF7D00', values: raw.map((item) => item.leftover ?? 0) }
    ];
    return { labels: raw.map((item) => item.date ?? ''), series, rangeDays: raw.length || 14 };
  }
  return { labels: raw.labels ?? [], series: raw.series ?? [] };
}

/**
 * 工作台近 N 天趋势（/dashboard/daily）。
 * 接口未上线或失败时返回 null，由调用方回退到 getTrend()；静默请求避免全局错误提示。
 * 后端字段固定为 statDate/newCount/fixed/open，对应趋势图的“新增 / 修复 / 遗留”。
 */
export async function getDailyTrend(days = 30): Promise<DashboardTrend | null> {
  try {
    const raw = await request<RawDailyPoint[]>({
      url: '/dashboard/daily',
      method: 'GET',
      params: { days },
      silent: true
    });
    if (!Array.isArray(raw)) {
      return null;
    }
    const points = [...raw].sort((a, b) => (a.statDate ?? '').localeCompare(b.statDate ?? ''));
    return {
      labels: points.map((item) => item.statDate ?? ''),
      rangeDays: days,
      series: [
        { key: 'new', name: '新增', color: '#165DFF', values: points.map((item) => item.newCount ?? 0) },
        { key: 'fixed', name: '修复', color: '#36CFC9', values: points.map((item) => item.fixed ?? 0) },
        { key: 'open', name: '遗留', color: '#FF7D00', values: points.map((item) => item.open ?? 0) }
      ]
    };
  } catch {
    return null;
  }
}

/** 责任人维度分布：兼容 assigneeId/assigneeName 字段命名与缺失的 open 计数。 */
export async function getOwners(): Promise<DashboardOwner[]> {
  const raw = await request<RawOwner[]>({ url: '/dashboard/owners', method: 'GET' });
  return (raw ?? []).map((item) => {
    const ownerId = item.ownerId ?? item.assigneeId ?? '';
    return {
      ownerId,
      ownerName: item.ownerName ?? item.assigneeName ?? String(ownerId),
      total: item.total ?? 0,
      open: item.open ?? item.total ?? 0,
      critical: item.critical ?? 0,
      high: item.high ?? 0,
      medium: item.medium ?? 0,
      low: item.low ?? 0,
      info: item.info ?? 0
    };
  });
}

/** 规则命中 TOP：后端使用 count，前端表格统一使用 hits。 */
export async function getTopRules(): Promise<TopRule[]> {
  const raw = await request<RawTopRule[]>({ url: '/dashboard/rules/top', method: 'GET' });
  return (raw ?? []).map((item) => ({
    ruleId: item.ruleId,
    ruleName: item.ruleName,
    severity: item.severity,
    language: item.language,
    hits: item.hits ?? item.count ?? 0,
    fpRate: item.fpRate
  }));
}
