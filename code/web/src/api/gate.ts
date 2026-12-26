import { request } from './http';
import type {
  GateConfig,
  GateConfigPayload,
  GateEvaluatePayload,
  GateResult,
  GateResultQuery,
  Id,
  PageResult
} from './types';

/** 读取门禁配置；不传 projectId 时返回全局默认配置。 */
export function getGateConfig(projectId?: Id): Promise<GateConfig> {
  return request<GateConfig>({
    url: '/gate/config',
    method: 'GET',
    params: projectId === undefined ? {} : { projectId }
  });
}

/** 保存门禁配置。 */
export function updateGateConfig(payload: GateConfigPayload): Promise<GateConfig> {
  return request<GateConfig>({ url: '/gate/config', method: 'PUT', data: payload });
}

/** 门禁判定。 */
export function evaluateGate(payload: GateEvaluatePayload): Promise<GateResult> {
  return request<GateResult>({ url: '/gate/evaluate', method: 'POST', data: payload });
}

/** 门禁历史判定结果。 */
export function listGateResults(params: GateResultQuery): Promise<PageResult<GateResult>> {
  return request<PageResult<GateResult>>({ url: '/gate/results', method: 'GET', params });
}
