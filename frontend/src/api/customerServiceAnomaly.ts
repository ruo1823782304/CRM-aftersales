import request from '../utils/request';

export interface ServiceAnomalyQuery {
  customerName?: string;
  responsible?: string;
  serviceType?: string;
  anomalyCategory?: string;
  status?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listServiceAnomalies = (params: ServiceAnomalyQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/customerServiceAnomaly/list', { params });

export const getServiceAnomaly = (id: number) =>
  request.get(`/crm/customerServiceAnomaly/${id}`);

export const submitProgress = (data: any) =>
  request.put('/crm/customerServiceAnomaly/progress', data);

export const submitNote = (data: any) =>
  request.put('/crm/customerServiceAnomaly/note', data);

export const concludeAnomaly = (id: number) =>
  request.put(`/crm/customerServiceAnomaly/conclude/${id}`);

export const dispatchAnomaly = (id: number, leaderNote: string) =>
  request.put(`/crm/customerServiceAnomaly/dispatch/${id}`, { leaderNote });

export const exportServiceAnomalies = (params: ServiceAnomalyQuery) =>
  request.get('/crm/customerServiceAnomaly/export', { params, responseType: 'blob' });

export const generateAnomalies = () =>
  request.get('/crm/customerServiceAnomaly/generate');
