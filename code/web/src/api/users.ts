import { request } from './http';
import type { CreateUserPayload, Id, PageResult, Role, User, UserQuery } from './types';

/** 用户分页列表；silent 用于仅做展示映射、失败不弹全局提示的场景。 */
export function listUsers(params: UserQuery, silent = false): Promise<PageResult<User>> {
  return request<PageResult<User>>({ url: '/users', method: 'GET', params, silent });
}

/** 新增用户。 */
export function createUser(payload: CreateUserPayload): Promise<User> {
  return request<User>({ url: '/users', method: 'POST', data: payload });
}

/** 停用用户。 */
export function disableUser(id: Id): Promise<User> {
  return request<User>({ url: `/users/${encodeURIComponent(String(id))}/disable`, method: 'POST' });
}

/** 启用用户。 */
export function enableUser(id: Id): Promise<User> {
  return request<User>({ url: `/users/${encodeURIComponent(String(id))}/enable`, method: 'POST' });
}

/** 角色列表：兼容后端分页结构 { items: [{ roleCode, roleDesc, dataScope }] }。 */
export async function listRoles(): Promise<Role[]> {
  const raw = await request<PageResult<Role> | Role[]>({ url: '/roles', method: 'GET' });
  const items = Array.isArray(raw) ? raw : raw.items ?? [];
  return items.map((item) => ({
    ...item,
    code: item.code ?? item.roleCode ?? '',
    name: item.name,
    description: item.description ?? item.roleDesc
  }));
}
