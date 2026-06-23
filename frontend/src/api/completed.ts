import request from '../utils/request';

/** 下载导入模板 */
export const downloadCompletedTemplate = () =>
  request.get('/crm/completed/importTemplate', { responseType: 'blob' });

/** 上传已完成数据 */
export const importCompletedData = (formData: FormData) =>
  request.post<any, { data: any }>('/crm/completed/importData', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000,
  });

/** 导入历史年份已完成数据，用于同期统计 */
export const importCompletedHistory = (formData: FormData, year: number) =>
  request.post<any, { data: any }>('/crm/completed/importHistory', formData, {
    params: { year },
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000,
  });

/** 获取上传记录列表 */
export const getUploadList = (deptId?: number) =>
  request.get<any, { data: any[] }>('/crm/completed/uploads', { params: { deptId } });

/** 获取当前用户最新上传记录 */
export const getLatestUpload = () =>
  request.get<any, { data: any }>('/crm/completed/latest');

/** 获取某sheet数据 */
export const getSheetData = (uploadId: number, sheetType: string) =>
  request.get<any, { data: any[] }>('/crm/completed/sheetData', { params: { uploadId, sheetType } });

/** 获取sheet列定义 */
export const getSheetColumns = (sheetType: string) =>
  request.get<any, { data: any[] }>(`/crm/completed/sheetColumns/${sheetType}`);

/** 汇总下级数据 */
export const consolidateCompleted = () =>
  request.post<any, { data: any }>('/crm/completed/consolidate');

export type CompletedSyncType = 'contract' | 'invoice' | 'payment';

/** 同步已完成数据到主表完成态（新签/开票/回款，全量回写） */
export const syncCompleted = (type: CompletedSyncType) =>
  request.post<any, { data: any }>('/crm/completed/sync', { type });

/** 导出为Excel */
export const exportCompleted = (uploadId: number) =>
  request.get('/crm/completed/export', { params: { uploadId }, responseType: 'blob' });
