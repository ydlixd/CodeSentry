import { request } from './http';
import type {
  Branch,
  Id,
  PageQuery,
  PageResult,
  Repo,
  RepoPayload,
  RepoTestRequest,
  RepoTestResult
} from './types';

/** 仓库分页列表。 */
export function listRepos(
  params: PageQuery & { projectId?: Id; status?: number | string }
): Promise<PageResult<Repo>> {
  return request<PageResult<Repo>>({ url: '/repos', method: 'GET', params });
}

/** 更新仓库（不新建）。 */
export function updateRepo(id: Id, payload: Partial<RepoPayload>): Promise<Repo> {
  return request<Repo>({ url: `/repos/${encodeURIComponent(String(id))}`, method: 'PUT', data: payload });
}

/** 删除仓库。 */
export function deleteRepo(id: Id): Promise<void> {
  return request<void>({ url: `/repos/${encodeURIComponent(String(id))}`, method: 'DELETE' });
}

/** 新增仓库（接入向导第三步完成后调用）。 */
export function createRepo(payload: RepoPayload): Promise<Repo> {
  return request<Repo>({ url: '/repos', method: 'POST', data: payload });
}

/** 连通性测试。 */
export function testRepoConnection(payload: RepoTestRequest): Promise<RepoTestResult> {
  // 后端返回 { reachable, message, branchCount, durationMs, protocol }，
  // 前端契约用 ok/latencyMs，这里统一归一，避免「可达却显示测试未通过」。
  return request<Record<string, unknown>>({
    url: '/repos/test-connection',
    method: 'POST',
    data: payload
  }).then((raw) => {
    const reachable = raw.reachable ?? raw.ok ?? false;
    return {
      ok: Boolean(reachable),
      message: (raw.message as string) || undefined,
      latencyMs: (raw.durationMs as number) ?? (raw.latencyMs as number) ?? undefined,
      defaultBranch: (raw.defaultBranch as string) || payload.defaultBranch,
      branchCount: (raw.branchCount as number) ?? undefined,
      protocol: (raw.protocol as string) ?? undefined,
      checks: (raw.checks as RepoTestResult['checks']) ?? undefined
    } as RepoTestResult;
  });
}

/** 触发仓库同步。 */
export function syncRepo(id: Id): Promise<Repo> {
  return request<Repo>({ url: `/repos/${encodeURIComponent(String(id))}/sync`, method: 'POST' });
}

/** 仓库分支列表。 */
export function listBranches(id: Id): Promise<Branch[]> {
  return request<Branch[]>({ url: `/repos/${encodeURIComponent(String(id))}/branches`, method: 'GET' });
}
