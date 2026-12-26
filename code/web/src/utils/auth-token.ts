/** 访问令牌与刷新令牌的本地存取，独立于 Pinia，避免请求层与状态层循环依赖。 */

const ACCESS_KEY = 'codesentry.accessToken';
const REFRESH_KEY = 'codesentry.refreshToken';

export interface StoredTokens {
  accessToken: string;
  refreshToken: string;
}

export function getAccessToken(): string {
  return window.localStorage.getItem(ACCESS_KEY) || '';
}

export function getRefreshToken(): string {
  return window.localStorage.getItem(REFRESH_KEY) || '';
}

export function setTokens(tokens: StoredTokens): void {
  window.localStorage.setItem(ACCESS_KEY, tokens.accessToken);
  if (tokens.refreshToken) {
    window.localStorage.setItem(REFRESH_KEY, tokens.refreshToken);
  }
}

export function clearTokens(): void {
  window.localStorage.removeItem(ACCESS_KEY);
  window.localStorage.removeItem(REFRESH_KEY);
}

export function hasToken(): boolean {
  return Boolean(getAccessToken());
}
