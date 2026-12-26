import { request } from './http';
import type { Id, Notification, PageResult } from './types';

/** 通知列表，支持按已读状态与业务类型过滤（通知中心使用）。 */
export function listNotifications(params?: {
  page?: number;
  size?: number;
  readFlag?: number;
  bizType?: string;
  keyword?: string;
}): Promise<PageResult<Notification>> {
  return request<PageResult<Notification>>({
    url: '/notifications',
    method: 'GET',
    params,
    silent: true
  });
}

/** 未读统计：总数与各业务类型分布。 */
export function unreadSummary(): Promise<{ total: number; byType: Record<string, number> }> {
  return request<{ total: number; byType: Record<string, number> }>({
    url: '/notifications/unread-summary',
    method: 'GET',
    silent: true
  });
}

/** 单条通知详情。 */
export function getNotification(id: Id): Promise<Notification> {
  return request<Notification>({
    url: `/notifications/${encodeURIComponent(String(id))}`,
    method: 'GET',
    silent: true
  });
}

/** 全部标记已读。 */
export function markAllRead(): Promise<number> {
  return request<number>({ url: '/notifications/read-all', method: 'PUT' });
}

/** 标记通知已读。 */
export function markNotificationRead(id: Id): Promise<void> {
  return request<void>({
    url: `/notifications/${encodeURIComponent(String(id))}/read`,
    method: 'PUT'
  });
}
