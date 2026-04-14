import request from '../utils/request';

export interface InvoiceAnomalyQuery {
  customerName?: string;
  paymentType?: string;
  anomalyCategory?: string;
  responsible?: string;
  status?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listInvoiceAnomalies = (params: InvoiceAnomalyQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/invoiceAnomaly/list', { params });

export const getInvoiceAnomaly = (id: number) =>
  request.get<any, { data: any }>(`/crm/invoiceAnomaly/${id}`);

export const submitInvoiceProgress = (data: {
  id: number;
  anomalyCategory: string;
  anomalyDetail: string;
  progress: string;
}) => request.put('/crm/invoiceAnomaly/progress', data);

export const submitInvoiceNote = (data: { id: number; leaderNote: string }) =>
  request.put('/crm/invoiceAnomaly/note', data);

export const concludeInvoiceAnomaly = (id: number) =>
  request.put(`/crm/invoiceAnomaly/conclude/${id}`);

export const dispatchInvoiceAnomaly = (id: number, leaderNote: string) =>
  request.put(`/crm/invoiceAnomaly/dispatch/${id}`, { leaderNote });

export const exportInvoiceAnomalies = (params: InvoiceAnomalyQuery) =>
  request.get('/crm/invoiceAnomaly/export', { params, responseType: 'blob' });

export const generateInvoiceAnomalies = () =>
  request.get('/crm/invoiceAnomaly/generate');
