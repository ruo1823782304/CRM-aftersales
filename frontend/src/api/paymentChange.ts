import request from '../utils/request';

export interface PaymentChangeQuery {
  customerName?: string;
  responsible?: string;
  status?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listPaymentChanges = (params: PaymentChangeQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/paymentChange/list', { params });

export const getPaymentChange = (id: number) =>
  request.get<any, { data: any }>(`/crm/paymentChange/${id}`);

export const submitPaymentChange = (data: {
  id: number;
  changedTime: string;
  cumulativeChangeTime: string;
  changeReason: string;
}) => request.put('/crm/paymentChange/submit', data);

export const concludePaymentChange = (id: number, approvalResult: string) =>
  request.put(`/crm/paymentChange/conclude/${id}`, { approvalResult });

export const dispatchPaymentChange = (id: number, approvalResult: string) =>
  request.put(`/crm/paymentChange/dispatch/${id}`, { approvalResult });

export const exportPaymentChanges = (params: PaymentChangeQuery) =>
  request.get('/crm/paymentChange/export', { params, responseType: 'blob' });

export const generatePaymentChanges = () =>
  request.get('/crm/paymentChange/generate');
