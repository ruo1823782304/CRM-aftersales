import type { SortQuery } from '../hooks/useRecordSort';
import request from '../utils/request';

export interface InvoiceQuery extends SortQuery {
  customerName?: string;
  paymentType?: string;
  needChange?: string;
  focus?: string;
  responsible?: string;
  expectedInvoiceTime?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listInvoices = (params: InvoiceQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/invoice/list', { params });

export const getInvoice = (id: number) =>
  request.get<any, { data: any }>(`/crm/invoice/${id}`);

export const addInvoice = (data: any) =>
  request.post('/crm/invoice', data);

export const updateInvoice = (data: any) =>
  request.put('/crm/invoice', data);

export const exportInvoices = (params: InvoiceQuery, ids?: number[]) =>
  request.get('/crm/invoice/export', {
    params: ids && ids.length ? { ids: ids.join(',') } : params,
    responseType: 'blob',
  });

export const downloadInvoiceTemplate = () =>
  request.get('/crm/invoice/importTemplate', { responseType: 'blob' });

export const importInvoices = (formData: FormData) =>
  request.post<any, any>('/crm/invoice/importData', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000,
  });

export const deleteInvoices = (ids: number[]) =>
  request.delete(`/crm/invoice/${ids.join(',')}`);
