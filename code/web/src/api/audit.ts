import { request } from './http';
import type {
  AuditEvent,
  AuditExportPayload,
  AuditPack,
  AuditQuery,
  AuditTimeline,
  Id,
  PageQuery,
  PageResult
} from './types';

export interface AuditOperationItem {
  id: Id;
  traceId?: string;
  username?: string;
  module?: string;
  action?: string;
  objectType?: string;
  objectId?: string;
  result?: string;
  clientIp?: string;
  beforeJson?: string;
  afterJson?: string;
  createdAt?: string;
}

export interface AuditOperationQuery extends PageQuery {
  username?: string;
  action?: string;
  module?: string;
  objectType?: string;
  result?: string;
  startTime?: string;
  endTime?: string;
  keyword?: string;
}

/** 结果审计事件分页检索。 */
export function listAuditResults(params: AuditQuery): Promise<PageResult<AuditEvent>> {
  return request<PageResult<AuditEvent>>({ url: '/audit/results', method: 'GET', params });
}

function mapAuditEvent(event: AuditEvent): AuditOperationItem {
  return {
    id: event.id,
    traceId: event.hashCur ? event.hashCur.slice(0, 12) : `SEQ-${event.seqNo}`,
    username: event.actorName,
    module: '问题流转',
    action: event.action,
    objectType: event.issueId ? 'ISSUE' : 'PROJECT',
    objectId: event.issueNo || (event.issueId ? String(event.issueId) : event.projectName || String(event.projectId)),
    result: 'SUCCESS',
    clientIp: event.source || '—',
    beforeJson: event.beforeJson,
    afterJson: event.afterJson,
    createdAt: event.occurredAt
  };
}

/**
 * 操作审计分页检索。
 * 优先使用 /audit/operations；该接口在旧后端尚未上线时静默回落到 /audit/results。
 */
export async function listAuditOperations(params: AuditOperationQuery): Promise<PageResult<AuditOperationItem>> {
  try {
    return await request<PageResult<AuditOperationItem>>({
      url: '/audit/operations',
      method: 'GET',
      params,
      silent: true
    });
  } catch {
    const fallback = await request<PageResult<AuditEvent>>({
      url: '/audit/results',
      method: 'GET',
      params: {
        page: params.page,
        size: params.size,
        action: params.action,
        actor: params.username,
        dateFrom: params.startTime,
        dateTo: params.endTime
      },
      silent: true
    });
    const items = (fallback.items ?? []).map(mapAuditEvent);
    return { total: fallback.total ?? items.length, page: fallback.page ?? params.page ?? 1, size: fallback.size ?? params.size ?? 20, items };
  }
}

/** 指定问题的审计事件时间线与哈希链状态。 */
export function getIssueTimeline(issueId: Id): Promise<AuditTimeline> {
  return request<AuditTimeline>({
    url: `/audit/results/${encodeURIComponent(String(issueId))}/timeline`,
    method: 'GET'
  });
}

/** 创建证据包导出任务。 */
export function createAuditExport(payload: AuditExportPayload): Promise<AuditPack> {
  return request<AuditPack>({ url: '/audit/exports', method: 'POST', data: payload });
}

/** 查询证据包导出状态。 */
export function getAuditExport(id: Id): Promise<AuditPack> {
  return request<AuditPack>({ url: `/audit/exports/${encodeURIComponent(String(id))}`, method: 'GET' });
}

/** 校验证据包签名与哈希链。 */
export function verifyAuditExport(id: Id): Promise<AuditPack> {
  return request<AuditPack>({
    url: `/audit/exports/${encodeURIComponent(String(id))}/verify`,
    method: 'POST'
  });
}
