import type { SortQuery } from '../hooks/useRecordSort';
import request from '../utils/request';

export interface SigningChangeQuery extends SortQuery {
  ids?: string;
  customerName?: string;
  responsible?: string;
  status?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listSigningChanges = (params: SigningChangeQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/signingChange/list', { params });

export const getSigningChange = (id: number) =>
  request.get<any, { data: any }>(`/crm/signingChange/${id}`);

export const saveSigningChange = (data: {
  id: number;
  changedTime: string;
  cumulativeChangeTime: string;
  changeReason: string;
}) => request.put('/crm/signingChange/save', data);

export const submitSigningChange = (data: {
  id: number;
  changedTime: string;
  cumulativeChangeTime: string;
  changeReason: string;
}) => request.put('/crm/signingChange/submit', data);

export const dispatchSigningChange = (id: number, approvalConclusion: '通过' | '不通过', approvalResult: string) =>
  request.put(`/crm/signingChange/dispatch/${id}`, { approvalConclusion, approvalResult });

export const exportSigningChanges = (params: SigningChangeQuery) =>
  request.get('/crm/signingChange/export', { params, responseType: 'blob' });

export const generateSigningChanges = () =>
  request.get<any, { data: number; msg: string }>('/crm/signingChange/generate');

export const importSigningChanges = (formData: FormData) =>
  request.post<any, { data: any }>('/crm/signingChange/importData', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
  });

export const downloadSigningChangeTemplate = () =>
  request.get('/crm/signingChange/importTemplate', { responseType: 'blob' });

export const deleteSigningChanges = (ids: number[]) =>
  request.delete(`/crm/signingChange/${ids.join(',')}`);
