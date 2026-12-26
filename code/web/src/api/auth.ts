import { request } from './http';
import type { LoginRequest, LoginResult, User, UserPreference } from './types';

/** 登录：返回访问令牌与刷新令牌。 */
export function login(payload: LoginRequest): Promise<LoginResult> {
  return request<LoginResult>({ url: '/auth/login', method: 'POST', data: payload, skipAuthRefresh: true });
}

/** 刷新访问令牌。 */
export function refresh(refreshToken: string): Promise<LoginResult> {
  return request<LoginResult>({
    url: '/auth/refresh',
    method: 'POST',
    data: { refreshToken },
    skipAuthRefresh: true
  });
}

/** 当前登录用户。 */
export function getMe(): Promise<User> {
  return request<User>({ url: '/auth/me', method: 'GET' });
}

/** 读取当前用户界面偏好。 */
export function getPreferences(): Promise<UserPreference> {
  return request<UserPreference>({ url: '/users/me/preferences', method: 'GET', silent: true });
}

/** 保存当前用户界面偏好。 */
export function updatePreferences(payload: UserPreference): Promise<UserPreference> {
  return request<UserPreference>({ url: '/users/me/preferences', method: 'PUT', data: payload, silent: true });
}
