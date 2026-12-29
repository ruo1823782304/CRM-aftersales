import type { SortQuery } from '../hooks/useRecordSort';
import request from '../utils/request';

export interface ProjectHandoverQuery extends SortQuery {
  customerName?: string;
  projectNo?: string;
  projectName?: string;
  serviceManager?: string;
  flowStatus?: string;
  pageNum?: number;
  pageSize?: number;
}

// ===== 清单 =====

export const listProjectHandovers = (params: ProjectHandoverQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/projectHandover/list', { params });

export const getProjectHandover = (id: number) =>
  request.get(`/crm/projectHandover/${id}`);

export const addProjectHandover = (data: any) =>
  request.post('/crm/projectHandover', data);

export const updateProjectHandover = (data: any) =>
  request.put('/crm/projectHandover', data);

export const updateProjectHandoverFocus = (id: number, adjustType: string) =>
  request.put('/crm/projectHandover/focus', { id, adjustType });

export const deleteProjectHandovers = (ids: number[]) =>
  request.delete(`/crm/projectHandover/${ids.join(',')}`);

export const exportProjectHandovers = (params: ProjectHandoverQuery, ids?: number[]) =>
  request.get('/crm/projectHandover/export', {
    params: ids && ids.length ? { ids: ids.join(',') } : params,
    responseType: 'blob',
  });

export const downloadHandoverTemplate = () =>
  request.get('/crm/projectHandover/importTemplate', { responseType: 'blob' });

export const importProjectHandovers = (formData: FormData) =>
  request.post<any, any>('/crm/projectHandover/importData', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000,
  });

// ===== 异常 =====

export interface HandoverAnomalyQuery extends SortQuery {
  customerName?: string;
  projectNo?: string;
  serviceManager?: string;
  anomalySituation?: string;
  status?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listHandoverAnomalies = (params: HandoverAnomalyQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/projectHandoverAnomaly/list', { params });

export const submitHandoverProgress = (data: any) =>
  request.put('/crm/projectHandoverAnomaly/progress', data);

export const submitHandoverNote = (data: { id: number; leaderNote: string }) =>
  request.put('/crm/projectHandoverAnomaly/note', data);

export const dispatchHandoverAnomaly = (id: number, leaderNote: string) =>
  request.put(`/crm/projectHandoverAnomaly/dispatch/${id}`, { leaderNote });

export const exportHandoverAnomalies = (params: HandoverAnomalyQuery) =>
  request.get('/crm/projectHandoverAnomaly/export', { params, responseType: 'blob' });

export const generateHandoverAnomalies = () =>
  request.get('/crm/projectHandoverAnomaly/generate');
