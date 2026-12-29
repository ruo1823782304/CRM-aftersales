import type { SortQuery } from '../hooks/useRecordSort';
import request from '../utils/request';

export interface ServiceDoneQuery extends SortQuery {
  customerName?: string;
  responsible?: string;
  serviceType?: string;
  focus?: string;
  taskStatus?: string;
  planYear?: number;
  planMonth?: number;
  expectedCompletionTime?: string | null;
  beginCompletionTime?: string;
  endCompletionTime?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listServiceDone = (params: ServiceDoneQuery) => {
  const { beginCompletionTime, endCompletionTime, ...rest } = params;
  return request.get<any, { rows: any[]; total: number }>('/crm/customerServiceDone/list', {
    params: {
      ...rest,
      'params[beginCompletionTime]': beginCompletionTime,
      'params[endCompletionTime]': endCompletionTime,
    },
  });
};

export const getServiceDone = (id: number) =>
  request.get(`/crm/customerServiceDone/${id}`);

export const addServiceDone = (data: any) =>
  request.post('/crm/customerServiceDone', data);

export const updateServiceDone = (data: any) =>
  request.put('/crm/customerServiceDone', data);

export const deleteServiceDone = (ids: number[]) =>
  request.delete(`/crm/customerServiceDone/${ids.join(',')}`);

export const exportServiceDone = (params: ServiceDoneQuery, ids?: number[]) => {
  const { beginCompletionTime, endCompletionTime, ...rest } = params;
  return request.get('/crm/customerServiceDone/export', {
    params: ids && ids.length ? { ids: ids.join(',') } : {
      ...rest,
      'params[beginCompletionTime]': beginCompletionTime,
      'params[endCompletionTime]': endCompletionTime,
    },
    responseType: 'blob',
  });
};

export const downloadDoneTemplate = () =>
  request.get('/crm/customerServiceDone/importTemplate', { responseType: 'blob' });

export const importServiceDone = (formData: FormData) =>
  request.post<any, any>('/crm/customerServiceDone/importData', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000,
  });
