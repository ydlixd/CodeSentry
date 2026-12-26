import { request } from './http';
import { safeJsonParse } from '@/utils/safe-json';
import type {
  Id,
  PageQuery,
  PageResult,
  RunFile,
  RunStage,
  ScanRun,
  ScanTask,
  ScanTaskPayload
} from './types';

/** 后端雪花 ID 超过 JS 安全整数范围，解析时保留为字符串，避免路由与二次查询丢精度。 */
const keepSnowflakeIds = [
  (data: unknown): unknown => {
    if (typeof data !== 'string') {
      return data;
    }
    // add by ydlixd 20261210 FE-QA-05：安全解析失败时保留原始文本，由 request 统一按“响应格式异常”抛出，不吞掉接口错误。
    return safeJsonParse<unknown>(data, data, 'tasks.keepSnowflakeIds', (_key, value) => {
      if (typeof value === 'number' && Number.isInteger(value) && !Number.isSafeInteger(value)) {
        return String(value);
      }
      return value;
    });
  }
];

/** 扫描任务（定义）分页列表。 */
export function listTasks(
  params: PageQuery & { projectId?: Id; repoId?: Id; enabled?: number }
): Promise<PageResult<ScanTask>> {
  return request<PageResult<ScanTask>>({ url: '/tasks', method: 'GET', params, transformResponse: keepSnowflakeIds });
}

/** 新建扫描任务。 */
export function createTask(payload: ScanTaskPayload): Promise<ScanTask> {
  return request<ScanTask>({ url: '/tasks', method: 'POST', data: payload });
}

/** 任务详情。 */
export function getTask(id: Id): Promise<ScanTask> {
  return request<ScanTask>({
    url: `/tasks/${encodeURIComponent(String(id))}`,
    method: 'GET',
    transformResponse: keepSnowflakeIds
  });
}

/** 更新任务。 */
export function updateTask(id: Id, payload: Partial<ScanTaskPayload>): Promise<ScanTask> {
  return request<ScanTask>({ url: `/tasks/${encodeURIComponent(String(id))}`, method: 'PUT', data: payload });
}

/** 删除任务。 */
export function deleteTask(id: Id): Promise<void> {
  return request<void>({ url: `/tasks/${encodeURIComponent(String(id))}`, method: 'DELETE' });
}

/** 立即执行任务的返回：后端只回传执行标识与状态，不含完整执行记录。 */
export interface RunTaskResult {
  runId: Id;
  runNo: string;
  status: string;
  queuedAt?: string;
}

/** 立即执行任务，返回新建的执行标识。 */
export function runTask(id: Id): Promise<RunTaskResult> {
  return request<RunTaskResult>({ url: `/tasks/${encodeURIComponent(String(id))}/run`, method: 'POST' });
}

/** 执行记录分页列表（任务列表页按执行记录展示）。 */
export function listRuns(
  params: PageQuery & {
    projectId?: Id;
    repoId?: Id;
    taskId?: Id;
    status?: string;
    scope?: string;
    sortBy?: string;
    sortOrder?: 'asc' | 'desc';
  }
): Promise<PageResult<ScanRun>> {
  return request<PageResult<ScanRun>>({ url: '/runs', method: 'GET', params, transformResponse: keepSnowflakeIds });
}

/** 执行记录详情。 */
export function getRun(id: Id): Promise<ScanRun> {
  return request<ScanRun>({
    url: `/runs/${encodeURIComponent(String(id))}`,
    method: 'GET',
    transformResponse: keepSnowflakeIds
  });
}

/** 执行阶段列表：兼容后端返回分页结构 { items } 或数组。 */
export async function listRunStages(id: Id): Promise<RunStage[]> {
  const raw = await request<RunStage[] | PageResult<RunStage>>({
    url: `/runs/${encodeURIComponent(String(id))}/stages`,
    method: 'GET'
  });
  if (Array.isArray(raw)) {
    return raw;
  }
  return raw.items ?? [];
}

/** 本次执行涉及的文件列表。 */
export function listRunFiles(
  id: Id,
  params?: PageQuery
): Promise<PageResult<RunFile>> {
  return request<PageResult<RunFile>>({
    url: `/runs/${encodeURIComponent(String(id))}/files`,
    method: 'GET',
    params
  });
}

/** 取消执行。 */
export function cancelRun(id: Id, reason?: string): Promise<void> {
  return request<void>({
    url: `/runs/${encodeURIComponent(String(id))}/cancel`,
    method: 'POST',
    data: { reason }
  });
}
