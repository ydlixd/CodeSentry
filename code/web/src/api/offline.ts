import { request } from './http';
import type {
  OfflineActivatePayload,
  OfflineImportPayload,
  OfflineLicense,
  OfflinePackage,
  OfflinePackageQuery,
  OfflineUpgrade,
  PageResult
} from './types';

/**
 * 离线包与许可接口。
 *
 * 接口尚未上线时后端返回 404（CS-SYS-1002）；这里统一静默请求，由页面展示错误码与空态，
 * 不伪造许可或导入成功状态。
 */

/** 当前部署的许可状态。 */
export function getLicense(): Promise<OfflineLicense> {
  return request<OfflineLicense>({ url: '/offline/license', method: 'GET', silent: true });
}

/** 粘贴许可文件内容并导入激活。 */
export function activateLicense(payload: OfflineActivatePayload): Promise<OfflineLicense> {
  return request<OfflineLicense>({
    url: '/offline/license/activate',
    method: 'POST',
    data: payload,
    silent: true,
    timeout: 60000
  });
}

/** 离线包导入记录（分页）。 */
export function listPackages(params: OfflinePackageQuery): Promise<PageResult<OfflinePackage>> {
  return request<PageResult<OfflinePackage>>({
    url: '/offline/packages',
    method: 'GET',
    params,
    silent: true
  });
}

/** 导入离线包：页面读取文件为 Base64，并提交手动填写的摘要与签名。 */
export function importPackage(payload: OfflineImportPayload): Promise<OfflinePackage> {
  return request<OfflinePackage>({
    url: '/offline/packages/import',
    method: 'POST',
    data: payload,
    silent: true,
    timeout: 300000
  });
}

/** 可升级的离线版本列表（契约当前返回空数组）。 */
export function listUpgrades(): Promise<OfflineUpgrade[]> {
  return request<OfflineUpgrade[]>({ url: '/offline/upgrades', method: 'GET', silent: true });
}
