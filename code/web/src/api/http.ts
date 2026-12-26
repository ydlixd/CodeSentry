import axios, {
  AxiosHeaders,
  type AxiosError,
  type AxiosInstance,
  type AxiosRequestConfig,
  type AxiosResponse,
  type InternalAxiosRequestConfig
} from 'axios';
import { Message } from '@arco-design/web-vue';
import type { ApiResponse, LoginResult } from './types';
import { clearTokens, getAccessToken, getRefreshToken, setTokens } from '@/utils/auth-token';
import { safeJsonParse } from '@/utils/safe-json';

const BASE_URL = import.meta.env.VITE_API_BASE_URL || '/api/codesentry/v1';

/** 业务请求配置：silent 为 true 时不弹出全局错误提示。 */
export interface CsRequestConfig extends AxiosRequestConfig {
  silent?: boolean;
  skipAuthRefresh?: boolean;
}

interface RetryConfig extends InternalAxiosRequestConfig {
  __retried?: boolean;
}

/** 业务异常，携带后端错误码与 traceId。 */
export class ApiError extends Error {
  readonly code: string;
  readonly traceId?: string;

  constructor(code: string, message: string, traceId?: string) {
    super(message);
    this.name = 'ApiError';
    this.code = code;
    this.traceId = traceId;
  }
}

let redirecting = false;

/** 清理会话并跳转登录页，保留原始地址用于登录后回跳。 */
export function redirectToLogin(): void {
  if (redirecting) {
    return;
  }
  if (window.location.hash.startsWith('#/login')) {
    return;
  }
  redirecting = true;
  const current = window.location.hash.replace(/^#/, '') || '/dashboard';
  const redirect = encodeURIComponent(current);
  window.location.assign(`/#/login?redirect=${redirect}`);
}

const http: AxiosInstance = axios.create({
  baseURL: BASE_URL,
  timeout: 30000
});

http.interceptors.request.use((config: InternalAxiosRequestConfig) => {
  const token = getAccessToken();
  if (token && !config.headers.has('Authorization')) {
    config.headers.set('Authorization', `Bearer ${token}`);
  }
  return config;
});

let refreshPromise: Promise<string | null> | null = null;

/** 使用 refreshToken 换取新的访问令牌；并发 401 只触发一次刷新。 */
async function refreshAccessToken(): Promise<string | null> {
  const refreshToken = getRefreshToken();
  if (!refreshToken) {
    return null;
  }
  if (!refreshPromise) {
    refreshPromise = axios
      .post<ApiResponse<LoginResult>>(
        `${BASE_URL}/auth/refresh`,
        { refreshToken },
        { timeout: 15000 }
      )
      .then((response) => {
        const body = response.data;
        if (!body || body.code !== '0' || !body.data?.accessToken) {
          return null;
        }
        setTokens({
          accessToken: body.data.accessToken,
          refreshToken: body.data.refreshToken || refreshToken
        });
        return body.data.accessToken;
      })
      .catch(() => null)
      .finally(() => {
        refreshPromise = null;
      });
  }
  return refreshPromise;
}

http.interceptors.response.use(
  (response: AxiosResponse) => response,
  async (error: AxiosError) => {
    const config = error.config as RetryConfig | undefined;
    const status = error.response?.status;
    if (status === 401 && config && !config.__retried && !(config as CsRequestConfig).skipAuthRefresh) {
      config.__retried = true;
      const token = await refreshAccessToken();
      if (token) {
        const headers = AxiosHeaders.from(config.headers);
        headers.set('Authorization', `Bearer ${token}`);
        config.headers = headers;
        return http.request(config);
      }
      clearTokens();
      Message.error('登录状态已失效，请重新登录');
      redirectToLogin();
    }
    return Promise.reject(error);
  }
);

function errorMessage(error: unknown): string {
  if (error instanceof ApiError) {
    return error.message;
  }
  if (axios.isAxiosError(error)) {
    const data = error.response?.data as Partial<ApiResponse<unknown>> | undefined;
    if (data && typeof data.message === 'string' && data.message) {
      return data.message;
    }
    if (error.code === 'ECONNABORTED') {
      return '请求超时，请稍后重试';
    }
    switch (error.response?.status) {
      case 400:
        return '请求参数不合法';
      case 403:
        return '没有权限执行该操作';
      case 404:
        return '请求的资源不存在';
      case 500:
        return '服务内部错误，请查看服务端日志';
      default:
        return '网络异常，无法连接服务端';
    }
  }
  return error instanceof Error ? error.message : '请求失败';
}

/** 统一请求：校验 { code, message, data }，失败时弹出错误提示并抛出 ApiError。 */
export async function request<T>(config: CsRequestConfig): Promise<T> {
  try {
    const response = await http.request<ApiResponse<T>>(config);
    const body = response.data;
    if (!body || typeof body.code !== 'string') {
      throw new ApiError('CS-SYS-1003', '响应格式异常');
    }
    if (body.code !== '0') {
      if (!config.silent) {
        Message.error(body.message || '请求失败');
      }
      throw new ApiError(body.code, body.message || '请求失败', body.traceId);
    }
    return body.data;
  } catch (error) {
    if (!(error instanceof ApiError) && !config.silent) {
      Message.error(errorMessage(error));
    }
    throw error;
  }
}

/** RFC 5987 / 普通 filename 解析，返回后端指定的下载文件名。 */
export function parseFileName(disposition: string | undefined, fallback: string): string {
  if (!disposition) {
    return fallback;
  }
  const encoded = /filename\*\s*=\s*([^']*)''([^;]+)/i.exec(disposition);
  if (encoded?.[2]) {
    try {
      return decodeURIComponent(encoded[2].trim().replace(/^"|"$/g, ''));
    } catch {
      return encoded[2].trim();
    }
  }
  const quoted = /filename\s*=\s*"([^"]+)"/i.exec(disposition);
  if (quoted?.[1]) {
    return quoted[1];
  }
  const plain = /filename\s*=\s*([^;]+)/i.exec(disposition);
  if (plain?.[1]) {
    return decodeURIComponent(plain[1].trim());
  }
  return fallback;
}

/** 触发浏览器下载。 */
export function saveBlob(blob: Blob, fileName: string): void {
  const url = window.URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = fileName;
  document.body.appendChild(anchor);
  anchor.click();
  document.body.removeChild(anchor);
  window.setTimeout(() => window.URL.revokeObjectURL(url), 1000);
}

export interface DownloadResult {
  blob: Blob;
  fileName: string;
}

/**
 * 下载二进制文件并解析 Content-Disposition 文件名。
 * 若后端以 JSON 返回（异步导出任务），提示用户并返回 null。
 */
export async function downloadFile(config: CsRequestConfig, fallbackName: string): Promise<DownloadResult | null> {
  const response = await http.request<Blob>({ ...config, responseType: 'blob' });
  const blob = response.data;
  const contentType = String(response.headers['content-type'] || '');
  const disposition = String(response.headers['content-disposition'] || '');
  if (contentType.includes('application/json')) {
    const text = await blob.text();
    // add by ydlixd 20261210 FE-QA-05：接口数据类不静默回退；非 JSON 响应通常是网关或服务端错误，向上抛出明确错误码。
    const body = safeJsonParse<ApiResponse<unknown> | null>(text, null, 'downloadFile');
    if (!body) {
      throw new ApiError('CS-SYS-1003', '导出响应格式异常，请稍后重试');
    }
    if (body.code !== '0') {
      Message.error(body.message || '导出失败');
      throw new ApiError(body.code, body.message || '导出失败', body.traceId);
    }
    Message.info(body.message || '导出任务已提交，请稍后在报表中心查看');
    return null;
  }
  return { blob, fileName: parseFileName(disposition, fallbackName) };
}

/** 下载并直接保存，返回文件名。 */
export async function downloadAndSave(config: CsRequestConfig, fallbackName: string): Promise<string | null> {
  const result = await downloadFile(config, fallbackName);
  if (!result) {
    return null;
  }
  saveBlob(result.blob, result.fileName);
  return result.fileName;
}

export { http, BASE_URL };
