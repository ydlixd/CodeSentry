import { request } from './http';
import type {
  Id,
  PageResult,
  ResultExclusion,
  ResultExclusionPayload,
  ResultExclusionQuery
} from './types';

/** 结果级黑白名单分页列表。 */
export function listResultExclusions(params: ResultExclusionQuery): Promise<PageResult<ResultExclusion>> {
  return request<PageResult<ResultExclusion>>({ url: '/result-exclusions', method: 'GET', params });
}

/** 新建结果级名单。 */
export function createResultExclusion(payload: ResultExclusionPayload): Promise<ResultExclusion> {
  return request<ResultExclusion>({ url: '/result-exclusions', method: 'POST', data: payload });
}

/** 审批通过名单。 */
export function approveResultExclusion(id: Id, remark?: string): Promise<ResultExclusion> {
  return request<ResultExclusion>({
    url: `/result-exclusions/${encodeURIComponent(String(id))}/approve`,
    method: 'PUT',
    data: { remark }
  });
}

/** 撤销名单。 */
export function revokeResultExclusion(id: Id, remark?: string): Promise<ResultExclusion> {
  return request<ResultExclusion>({
    url: `/result-exclusions/${encodeURIComponent(String(id))}/revoke`,
    method: 'PUT',
    data: { remark }
  });
}
