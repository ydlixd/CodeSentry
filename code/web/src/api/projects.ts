import { request } from './http';
import type {
  Id,
  PageQuery,
  PageResult,
  Project,
  ProjectMember,
  ProjectPayload
} from './types';

/** 项目分页列表。 */
export function listProjects(
  params: PageQuery & { status?: number | string; sortBy?: string; sortOrder?: 'asc' | 'desc' }
): Promise<PageResult<Project>> {
  return request<PageResult<Project>>({ url: '/projects', method: 'GET', params });
}

/** 新建项目。 */
export function createProject(payload: ProjectPayload): Promise<Project> {
  return request<Project>({ url: '/projects', method: 'POST', data: payload });
}

/** 项目详情。 */
export function getProject(id: Id): Promise<Project> {
  return request<Project>({ url: `/projects/${encodeURIComponent(String(id))}`, method: 'GET' });
}

/** 更新项目。 */
export function updateProject(id: Id, payload: Partial<ProjectPayload>): Promise<Project> {
  return request<Project>({ url: `/projects/${encodeURIComponent(String(id))}`, method: 'PUT', data: payload });
}

/** 删除项目。 */
export function deleteProject(id: Id): Promise<void> {
  return request<void>({ url: `/projects/${encodeURIComponent(String(id))}`, method: 'DELETE' });
}

/** 项目成员列表。 */
export function listProjectMembers(id: Id, params?: PageQuery): Promise<PageResult<ProjectMember>> {
  return request<PageResult<ProjectMember>>({
    url: `/projects/${encodeURIComponent(String(id))}/members`,
    method: 'GET',
    params
  });
}

/** 添加项目成员。 */
export function addProjectMember(id: Id, payload: { userId: Id; roleCode: string }): Promise<ProjectMember> {
  return request<ProjectMember>({
    url: `/projects/${encodeURIComponent(String(id))}/members`,
    method: 'POST',
    data: payload
  });
}

/** 移除项目成员。 */
export function removeProjectMember(id: Id, userId: Id): Promise<void> {
  return request<void>({
    url: `/projects/${encodeURIComponent(String(id))}/members/${encodeURIComponent(String(userId))}`,
    method: 'DELETE'
  });
}
