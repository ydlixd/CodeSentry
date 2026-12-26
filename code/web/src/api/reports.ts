import { downloadFile, saveBlob, request } from './http';
import type {
  Id,
  PageResult,
  Report,
  ReportFormat,
  ReportPayload,
  ReportQuery,
  ReportTemplate
} from './types';

/** 报表分页列表。 */
/** 后端返回 fileSize/rowCount，前端契约用 sizeBytes/rowCount，这里统一归一。 */
function normalizeReport(raw: Report & Record<string, unknown>): Report {
  const size = raw.sizeBytes ?? (raw.fileSize as number | undefined);
  return { ...raw, sizeBytes: size };
}

export function listReports(params: ReportQuery): Promise<PageResult<Report>> {
  return request<PageResult<Report>>({ url: '/reports', method: 'GET', params }).then((page) => ({
    ...page,
    items: (page.items ?? []).map((item) => normalizeReport(item as Report & Record<string, unknown>))
  }));
}

/** 创建报表生成任务。 */
export function createReport(payload: ReportPayload): Promise<Report> {
  return request<Report>({ url: '/reports', method: 'POST', data: payload });
}

/** 报表详情。 */
export function getReport(id: Id): Promise<Report> {
  return request<Report>({ url: `/reports/${encodeURIComponent(String(id))}`, method: 'GET' })
    .then((item) => normalizeReport(item as Report & Record<string, unknown>));
}

/** 下载报表文件，返回落盘文件名；返回 null 表示后端转异步导出。 */
export async function downloadReport(id: Id, format?: ReportFormat): Promise<string | null> {
  const extension = format === 'EXCEL' ? 'xlsx' : (format || 'pdf').toLowerCase();
  const result = await downloadFile(
    {
      url: `/reports/${encodeURIComponent(String(id))}/download`,
      method: 'GET',
      params: format ? { format } : undefined,
      timeout: 120000
    },
    `codesentry-report-${String(id)}.${extension}`
  );
  if (!result) {
    return null;
  }
  saveBlob(result.blob, result.fileName);
  return result.fileName;
}

/** 可用报表模板。 */
export function listTemplates(): Promise<ReportTemplate[]> {
  return request<ReportTemplate[]>({ url: '/reports/templates', method: 'GET' });
}

/** 报表预览模型：与下载件同源，前端据此渲染章节与表格。 */
export function getReportModel(id: Id): Promise<Record<string, unknown>> {
  return request<Record<string, unknown>>({
    url: `/reports/${encodeURIComponent(String(id))}/model`,
    method: 'GET',
    timeout: 60000
  });
}
