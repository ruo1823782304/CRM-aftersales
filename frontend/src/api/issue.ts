import type { SortQuery } from '../hooks/useRecordSort';
import request from '../utils/request';

export interface IssueQuery extends SortQuery {
  issueNo?: string;
  customerName?: string;
  productSolution?: string;
  currentStatus?: string;
  issueStatus?: string;
  anomalySituation?: string;
  primaryResponsible?: string;
  starred?: number;
  pageNum?: number;
  pageSize?: number;
}

// ========== 问题清单 ==========

export const listIssues = (params: IssueQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/issue/list', { params });

export const getIssue = (id: number) =>
  request.get<any, { data: any }>(`/crm/issue/${id}`);

export const addIssue = (data: any) =>
  request.post('/crm/issue', data);

export const updateIssue = (data: any) =>
  request.put('/crm/issue', data);

export const updateIssueStar = (id: number, starred: number) =>
  request.put(`/crm/issue/${id}/star`, { starred });

export const deleteIssues = (ids: number[]) =>
  request.delete(`/crm/issue/${ids.join(',')}`);

export const exportIssues = (params: IssueQuery, ids?: number[]) =>
  request.get('/crm/issue/export', {
    params: ids && ids.length ? { ids: ids.join(',') } : params,
    responseType: 'blob',
  });

export const downloadIssueTemplate = () =>
  request.get('/crm/issue/importTemplate', { responseType: 'blob' });

export const importIssues = (formData: FormData) =>
  request.post<any, any>('/crm/issue/importData', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000,
  });

export const getProductSolutions = () =>
  request.get<any, { data: string[] }>('/crm/issue/productSolutions');

export const getIssueCustomerNames = () =>
  request.get<any, { data: string[] }>('/crm/issue/customerNames');

// ========== 问题异常 ==========

export const listIssueAnomalies = (params: IssueQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/issue/anomaly/list', { params });

export const markAnomaly = (data: { id: number; anomalySituation: string }) =>
  request.put('/crm/issue/anomaly/markAnomaly', data);

export const generateIssueAnomalies = () =>
  request.get<any, { data: number; msg: string }>('/crm/issue/anomaly/generate');

export const submitIssueProgress = (data: any) =>
  request.put('/crm/issue/anomaly/progress', data);

export const submitIssueNote = (data: { id: number; leaderNote: string }) =>
  request.put('/crm/issue/anomaly/note', data);

export const dispatchIssueAnomaly = (id: number, leaderNote: string) =>
  request.put(`/crm/issue/anomaly/dispatch/${id}`, { leaderNote });
