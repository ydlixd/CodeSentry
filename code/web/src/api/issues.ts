import { request } from './http';
import { downloadReport } from './reports';
import type {
  Id,
  Issue,
  IssueActionPayload,
  IssueAssignPayload,
  IssueBatchPayload,
  IssueEvent,
  IssueExportPayload,
  IssueQuery,
  PageResult,
  ReportFormat
} from './types';

/** 问题分页列表。 */
export function listIssues(params: IssueQuery): Promise<PageResult<Issue>> {
  return request<PageResult<Issue>>({ url: '/issues', method: 'GET', params });
}

/** 详情接口兼容两种返回：直接返回 Issue，或返回 { issue, waiver, events, ... } 聚合结构。 */
interface IssueDetailPayload {
  issue: Issue;
  projectName?: string;
  repoName?: string;
  waiver?: Issue['waiver'];
}

function isIssueDetailPayload(value: unknown): value is IssueDetailPayload {
  if (typeof value !== 'object' || value === null || !('issue' in value)) {
    return false;
  }
  return Boolean((value as { issue?: unknown }).issue);
}

/** 问题详情（自动解包聚合结构，并合并顶层豁免信息）。 */
export async function getIssue(id: Id): Promise<Issue> {
  const raw = await request<Issue | IssueDetailPayload>({
    url: `/issues/${encodeURIComponent(String(id))}`,
    method: 'GET'
  });
  if (isIssueDetailPayload(raw)) {
    // 后端把项目名/仓库名放在 detail 顶层，需合并进 issue，否则详情页只会显示 ID
    return {
      ...raw.issue,
      projectName: raw.issue.projectName ?? raw.projectName,
      repoName: raw.issue.repoName ?? raw.repoName,
      waiver: raw.issue.waiver ?? raw.waiver ?? null
    };
  }
  return raw;
}

/** 问题流转事件：兼容直接数组与分页结构 { total, items }。 */
export async function listIssueEvents(id: Id): Promise<IssueEvent[]> {
  const raw = await request<IssueEvent[] | PageResult<IssueEvent>>({
    url: `/issues/${encodeURIComponent(String(id))}/events`,
    method: 'GET',
    params: { page: 1, size: 200 }
  });
  return Array.isArray(raw) ? raw : raw?.items ?? [];
}

/** 指派责任人。 */
export function assignIssue(id: Id, payload: IssueAssignPayload): Promise<Issue> {
  return request<Issue>({
    url: `/issues/${encodeURIComponent(String(id))}/assign`,
    method: 'POST',
    data: payload
  });
}

/** 标记已修复。 */
export function fixIssue(id: Id, payload?: IssueActionPayload): Promise<Issue> {
  return request<Issue>({
    url: `/issues/${encodeURIComponent(String(id))}/fix`,
    method: 'POST',
    data: payload ?? {}
  });
}

/** 标记误报。 */
export function markFalsePositive(id: Id, payload: IssueActionPayload): Promise<Issue> {
  return request<Issue>({
    url: `/issues/${encodeURIComponent(String(id))}/false-positive`,
    method: 'POST',
    data: payload
  });
}

/** 申请/登记豁免。 */
export function waiveIssue(id: Id, payload: IssueActionPayload): Promise<Issue> {
  return request<Issue>({
    url: `/issues/${encodeURIComponent(String(id))}/waive`,
    method: 'POST',
    data: payload
  });
}

/** 重新打开。 */
export function reopenIssue(id: Id, payload?: IssueActionPayload): Promise<Issue> {
  return request<Issue>({
    url: `/issues/${encodeURIComponent(String(id))}/reopen`,
    method: 'POST',
    data: payload ?? {}
  });
}

/** 关闭问题。 */
export function closeIssue(id: Id, payload?: IssueActionPayload): Promise<Issue> {
  return request<Issue>({
    url: `/issues/${encodeURIComponent(String(id))}/close`,
    method: 'POST',
    data: payload ?? {}
  });
}

/** 发起复测。 */
export function retestIssue(id: Id, payload?: IssueActionPayload): Promise<Issue> {
  return request<Issue>({
    url: `/issues/${encodeURIComponent(String(id))}/retest`,
    method: 'POST',
    data: payload ?? {}
  });
}

/** 批量操作：指派 / 误报 / 修复 / 关闭 / 豁免。 */
export function batchIssues(payload: IssueBatchPayload): Promise<{ affected?: number }> {
  return request<{ affected?: number }>({ url: '/issues/batch', method: 'POST', data: payload });
}

/**
 * 导出问题清单（PDF / Excel / Word）。
 * 后端直接返回二进制文件时解析 Content-Disposition 文件名；返回 JSON 时视为异步任务。
 */
/**
 * 导出问题清单。
 *
 * <p>后端同步生成报表并返回报表对象（JSON），文件通过 /reports/{id}/download 取回。
 * 此前只按二进制响应处理，遇到 JSON 便当作"异步任务已提交"，于是既没下载文件、
 * 用户也以为点了没反应。</p>
 */
export async function exportIssues(
  payload: IssueExportPayload,
  fallbackFormat: ReportFormat
): Promise<string | null> {
  const report = await request<{ id: Id; reportNo?: string; fileName?: string; status?: string }>({
    url: '/issues/export',
    method: 'POST',
    data: payload,
    timeout: 180000
  });
  if (!report || !report.id) {
    return null;
  }
  const downloaded = await downloadReport(report.id, fallbackFormat);
  if (downloaded) {
    return downloaded;
  }
  // 文件暂不可下载时，至少提示报表已生成，可去报表中心取
  return report.fileName || report.reportNo || '报表已生成，请到报表中心下载';
}
