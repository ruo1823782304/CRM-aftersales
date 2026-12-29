import request from '../utils/request';
export interface ForecastField { key: string; label: string; type: 'text' | 'date' | 'amount' | 'enum'; options: string[]; editable: boolean }
export type ForecastRow = Record<string, any>;
export interface ForecastOptions {
  fields: ForecastField[]; version: number; canDelete: boolean; writableOwnerIds: number[];
  originalUsageOptions: string[];
  managerOptions: { userId: number; nickName: string }[]; writableManagers: { userId: number; nickName: string }[];
}
const base = '/crm/signForecast';
export const forecastOptions = () => request.get<any, { data: ForecastOptions }>(`${base}/options`);
export const forecastList = (params: Record<string, any>) => request.get<any, { rows: ForecastRow[]; total: number }>(`${base}/list`, { params });
export const forecastSave = (row: ForecastRow, id?: number) => id ? request.put(`${base}/${id}`, row) : request.post(base, row);
export const forecastDelete = (ids: React.Key[]) => request.delete(`${base}/${ids.join(',')}`);
export const forecastSettings = (fields: ForecastField[], version: number) => request.put(`${base}/settings`, { fields, version });
export const forecastDownload = (template: boolean, params: Record<string, any>) => request.get(`${base}/${template ? 'importTemplate' : 'export'}`, { params, responseType: 'blob' });
export const forecastImport = (file: File) => { const body = new FormData(); body.append('file', file); return request.post<any, { data: { inserted: number; updated: number } }>(`${base}/importData`, body, { timeout: 300000 }); };
export interface ForecastProblem {
  recordId: string; customerName: string; productName: string; serviceManager: string;
  fieldKey: string; field: string; originalValue: string; rule: string; reason: string;
}
export interface ForecastCheck {
  checkId: string; checkedAt: string; checkedRecords: number; problemRecords: number; problemCount: number;
  problems: ForecastProblem[]; formulaNotice: string; canExport: boolean;
}
export const forecastCheck = () => request.post<any, { data: ForecastCheck }>(`${base}/check`, undefined, { timeout: 300000 });
export const forecastCheckDownload = (checkId: string) => request.get(`${base}/check/export`, { params: { checkId }, responseType: 'blob' });
