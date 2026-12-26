/** 通用格式化工具：时间、时长、字节、数字与安全转义。 */

import { safeJsonParse } from './safe-json';

export function formatDateTime(value?: string | number | null): string {
  if (value === undefined || value === null || value === '') {
    return '—';
  }
  if (typeof value === 'number') {
    const date = new Date(value);
    return Number.isNaN(date.getTime()) ? '—' : formatDateObject(date);
  }
  const normalized = value.replace('T', ' ').replace(/\.\d+/, '').replace(/Z$/, '');
  return normalized.length >= 19 ? normalized.slice(0, 19) : normalized;
}

export function formatDate(value?: string | null): string {
  if (!value) {
    return '—';
  }
  return formatDateTime(value).slice(0, 10);
}

export function formatShortDateTime(value?: string | null): string {
  const text = formatDateTime(value);
  return text === '—' ? text : text.slice(5, 16);
}

export function formatDateObject(date: Date): string {
  const pad = (n: number): string => (n < 10 ? `0${n}` : String(n));
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(
    date.getMinutes()
  )}:${pad(date.getSeconds())}`;
}

export function nowText(): string {
  return formatDateObject(new Date());
}

export function todayText(): string {
  return formatDateObject(new Date()).slice(0, 10);
}

export function daysAgoText(days: number): string {
  const date = new Date();
  date.setDate(date.getDate() - days);
  return formatDateObject(date).slice(0, 10);
}

export function formatDuration(ms?: number | null): string {
  if (ms === undefined || ms === null || Number.isNaN(ms)) {
    return '—';
  }
  if (ms < 1000) {
    return `${Math.round(ms)} 毫秒`;
  }
  const seconds = Math.floor(ms / 1000);
  if (seconds < 60) {
    return `${seconds} 秒`;
  }
  const minutes = Math.floor(seconds / 60);
  const rest = seconds % 60;
  if (minutes < 60) {
    return rest ? `${minutes} 分 ${rest} 秒` : `${minutes} 分`;
  }
  const hours = Math.floor(minutes / 60);
  return `${hours} 小时 ${minutes % 60} 分`;
}

export function formatBytes(bytes?: number | null): string {
  if (bytes === undefined || bytes === null || bytes <= 0) {
    return '—';
  }
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  let value = bytes;
  let index = 0;
  while (value >= 1024 && index < units.length - 1) {
    value /= 1024;
    index += 1;
  }
  return `${value.toFixed(index === 0 ? 0 : 1)} ${units[index]}`;
}

export function formatNumber(value?: number | null): string {
  if (value === undefined || value === null || Number.isNaN(value)) {
    return '0';
  }
  return String(value).replace(/\B(?=(\d{3})+(?!\d))/g, ',');
}

export function percent(part: number, total: number): number {
  if (!total) {
    return 0;
  }
  return Math.round((part / total) * 1000) / 10;
}

export function idText(value: unknown): string {
  if (value === undefined || value === null) {
    return '';
  }
  return String(value);
}

export function escapeHtml(value: string): string {
  return value
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

export function prettyJson(value?: string | null): string {
  if (!value) {
    return '—';
  }
  // add by ydlixd 20261210 FE-QA-05：展示类 JSON 解析失败时回退原文；JSON.parse 成功时不会返回 undefined。
  const parsed = safeJsonParse<unknown>(value, undefined, 'prettyJson');
  return parsed === undefined ? value : JSON.stringify(parsed, null, 2);
}

export function truncateMiddle(value: string, head = 12, tail = 8): string {
  if (value.length <= head + tail + 1) {
    return value;
  }
  return `${value.slice(0, head)}…${value.slice(-tail)}`;
}

export function downloadTextFile(content: string, fileName: string, mime = 'text/plain;charset=utf-8'): void {
  const blob = new Blob([content], { type: mime });
  const url = window.URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = fileName;
  document.body.appendChild(anchor);
  anchor.click();
  document.body.removeChild(anchor);
  window.setTimeout(() => window.URL.revokeObjectURL(url), 1000);
}
