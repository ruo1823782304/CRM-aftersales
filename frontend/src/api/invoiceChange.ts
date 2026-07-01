import request from '../utils/request';

export interface InvoiceChangeQuery {
  customerName?: string;
  responsible?: string;
  status?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listInvoiceChanges = (params: InvoiceChangeQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/invoiceChange/list', { params });

export const getInvoiceChange = (id: number) =>
  request.get<any, { data: any }>(`/crm/invoiceChange/${id}`);

export const submitInvoiceChange = (data: {
  id: number;
  changedTime: string;
  cumulativeChangeTime: string;
  changeReason: string;
}) => request.put('/crm/invoiceChange/submit', data);

export const dispatchInvoiceChange = (id: number, approvalResult: string) =>
  request.put(`/crm/invoiceChange/dispatch/${id}`, { approvalResult });

export const exportInvoiceChanges = (params: InvoiceChangeQuery) =>
  request.get('/crm/invoiceChange/export', { params, responseType: 'blob' });

export const generateInvoiceChanges = () =>
  request.get('/crm/invoiceChange/generate');

export const importInvoiceChanges = (formData: FormData) =>
  request.post<any, { data: any }>('/crm/invoiceChange/importData', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
  });

export const downloadInvoiceChangeTemplate = () =>
  request.get('/crm/invoiceChange/importTemplate', { responseType: 'blob' });

export const deleteInvoiceChanges = (ids: number[]) =>
  request.delete(`/crm/invoiceChange/${ids.join(',')}`);
