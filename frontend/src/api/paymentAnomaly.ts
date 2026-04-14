import request from '../utils/request';

export interface PaymentAnomalyQuery {
  customerName?: string;
  anomalyCategory?: string;
  responsible?: string;
  status?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listPaymentAnomalies = (params: PaymentAnomalyQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/paymentAnomaly/list', { params });

export const getPaymentAnomaly = (id: number) =>
  request.get<any, { data: any }>(`/crm/paymentAnomaly/${id}`);

export const submitPaymentProgress = (data: {
  id: number;
  anomalyCategory: string;
  anomalyDetail: string;
  progress: string;
}) => request.put('/crm/paymentAnomaly/progress', data);

export const submitPaymentNote = (data: { id: number; leaderNote: string }) =>
  request.put('/crm/paymentAnomaly/note', data);

export const concludePaymentAnomaly = (id: number) =>
  request.put(`/crm/paymentAnomaly/conclude/${id}`);

export const dispatchPaymentAnomaly = (id: number, leaderNote: string) =>
  request.put(`/crm/paymentAnomaly/dispatch/${id}`, { leaderNote });

export const exportPaymentAnomalies = (params: PaymentAnomalyQuery) =>
  request.get('/crm/paymentAnomaly/export', { params, responseType: 'blob' });

export const generatePaymentAnomalies = () =>
  request.get('/crm/paymentAnomaly/generate');
