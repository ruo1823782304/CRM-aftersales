import type { SortQuery } from '../hooks/useRecordSort';
import request from '../utils/request';

export interface MojiadiQuery extends SortQuery {
  focusType?: string;
  maintainType?: string;
  serviceManager?: string;
  beforeCustomerName?: string;
  beforeProductName?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listMojiadis = (params: MojiadiQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/mojiadi/list', { params });

export const getMojiadi = (id: number) =>
  request.get(`/crm/mojiadi/${id}`);

export const addMojiadi = (data: any) =>
  request.post('/crm/mojiadi', data);

export const updateMojiadi = (data: any) =>
  request.put('/crm/mojiadi', data);

export const updateMojiadiFocus = (id: number, focusType: string) =>
  request.put('/crm/mojiadi/focus', { id, focusType });

export const completeOwnMojiadis = () =>
  request.put<any, { msg: string; data: number }>('/crm/mojiadi/completeOwn');

export const deleteMojiadis = (ids: number[]) =>
  request.delete(`/crm/mojiadi/${ids.join(',')}`);

export const exportMojiadis = (params: MojiadiQuery, ids?: number[]) =>
  request.get('/crm/mojiadi/export', {
    params: ids && ids.length ? { ids: ids.join(',') } : params,
    responseType: 'blob',
  });

export const downloadMojiadiTemplate = () =>
  request.get('/crm/mojiadi/importTemplate', { responseType: 'blob' });

export const importMojiadis = (formData: FormData) =>
  request.post<any, any>('/crm/mojiadi/importData', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000,
  });
