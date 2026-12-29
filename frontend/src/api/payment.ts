import type { SortQuery } from '../hooks/useRecordSort';
import request from '../utils/request';

export interface PaymentQuery extends SortQuery {
  customerName?: string;
  paymentType?: string;
  needChange?: string;
  focus?: string;
  expectedPaymentTime?: string;
  responsible?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listPayments = (params: PaymentQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/payment/list', { params });

export const getPayment = (id: number) =>
  request.get<any, { data: any }>(`/crm/payment/${id}`);

export const addPayment = (data: any) =>
  request.post('/crm/payment', data);

export const updatePayment = (data: any) =>
  request.put('/crm/payment', data);

export const exportPayments = (params: PaymentQuery, ids?: number[]) =>
  request.get('/crm/payment/export', {
    params: { ...params, ids: ids?.join(',') },
    responseType: 'blob',
  });

export const downloadPaymentTemplate = () =>
  request.get('/crm/payment/importTemplate', { responseType: 'blob' });

export const importPayments = (formData: FormData) =>
  request.post<any, any>('/crm/payment/importData', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000,
  });

export const deletePayments = (ids: number[]) =>
  request.delete(`/crm/payment/${ids.join(',')}`);
