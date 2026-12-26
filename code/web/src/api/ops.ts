import { request } from './http';
import type { OpsEngine, OpsQueue, OpsResource } from './types';

/** 队列状态。 */
export function getQueue(): Promise<OpsQueue> {
  return request<OpsQueue>({ url: '/ops/queue', method: 'GET' });
}

/** 引擎状态。 */
export function getEngines(): Promise<OpsEngine[]> {
  return request<OpsEngine[]>({ url: '/ops/engines', method: 'GET' });
}

/** 资源占用。 */
export function getResources(): Promise<OpsResource[]> {
  return request<OpsResource[]>({ url: '/ops/resources', method: 'GET' });
}
