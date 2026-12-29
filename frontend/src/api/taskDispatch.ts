import type { SortQuery } from '../hooks/useRecordSort';
import request from '../utils/request';

export interface DispatchContractQuery extends SortQuery {
  taskName?: string;
  customerName?: string;
  productMode?: string;
  responsible?: string;
  taskYear?: number;
  pageNum?: number;
  pageSize?: number;
}

export interface DispatchTaskQuery extends SortQuery {
  'params[dataScope]'?: string;
  source?: string;
  status?: string;
  businessStatus?: string;
  keyword?: string;
  customerName?: string;
  moduleKeyword?: string;
  responsible?: string;
  taskYear?: number;
  pageNum?: number;
  pageSize?: number;
}

// ===== 新签任务源 列表/导出 =====
export const listDispatchContracts = (params: DispatchContractQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/dispatch/list', { params });

export const exportDispatchContracts = (params: DispatchContractQuery) =>
  request.get('/crm/dispatch/export', { params, responseType: 'blob' });

// ===== 导入 + 分析 =====
export const importContractTasks = (formData: FormData) =>
  request.post<any, any>('/crm/dispatch/importContract', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000,
  });

export const importServiceTasks = (formData: FormData) =>
  request.post<any, any>('/crm/dispatch/importService', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000,
  });

export const downloadDispatchTemplate = (type: 'contract' | 'service') =>
  request.get(`/crm/dispatch/importTemplate/${type}`, { responseType: 'blob' });

export const getDispatchAnalysis = (year?: number) =>
  request.get<any, { data: any }>('/crm/dispatch/analysis', { params: { year } });

// ===== 节点生成 / 下发计划 =====
export const generateDispatchNodes = (year?: number) =>
  request.post<any, { msg: string }>('/crm/dispatch/generate', null, { params: { year } });

export const getDispatchPlan = (params: { year?: number; source?: string; status?: string }) =>
  request.get<any, { data: any[] }>('/crm/dispatch/plan', { params });

// 年份选项：服务端当前年度 + 任务库已有年度（避免前端按浏览器时钟取年导致看不到数据）
export const getDispatchYears = () =>
  request.get<any, { data: { currentYear: number; years: number[] } }>('/crm/dispatch/years');

export const dispatchNow = () =>
  request.post<any, { msg: string }>('/crm/dispatch/dispatch');

// ===== 我的任务 / 台账 =====
export const getMyDispatchTasks = (params: DispatchTaskQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/dispatch/myTasks', { params });

export const getDispatchLedger = (params: DispatchTaskQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/dispatch/ledger', { params });

export const exportDispatchTasks = (params: DispatchTaskQuery) =>
  request.get('/crm/dispatch/exportTask', { params, responseType: 'blob' });

export type ProcessDispatchTaskData =
  | {
      id: number;
      processTime: string;
      processDesc: string;
      submitPath: string;
    }
  | {
      id: number;
      completionMethod: '现场' | '远程';
      completionTime: string;
      contact: string;
      visitEmailFeedbackTime?: string;
      remainingIssues?: string;
    };

export const processDispatchTask = (data: ProcessDispatchTaskData) =>
  request.put<any, { msg: string }>('/crm/dispatch/process', data);

export const deleteDispatchTasks = (ids: number[]) =>
  request.delete(`/crm/dispatch/${ids.join(',')}`);

// ===== 登录到期弹窗 =====
export const getOverdueAlert = () =>
  request.get<any, { data: any[] }>('/crm/dispatch/overdueAlert');

export const snoozeOverdueAlert = (source: string, days: number) =>
  request.post<any, any>('/crm/dispatch/overdueAlert/snooze', { source, days });
