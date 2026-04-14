import request from '../utils/request';

export interface AnomalyQuery {
  customerName?: string;
  productMode?: string;
  anomalyCategory?: string;
  responsible?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listAnomalies = (params: AnomalyQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/contractAnomaly/list', { params });

export const getAnomaly = (id: number) =>
  request.get<any, { data: any }>(`/crm/contractAnomaly/${id}`);

export const submitProgress = (data: {
  id: number;
  anomalyCategory: string;
  anomalyDetail: string;
  progress: string;
}) => request.put('/crm/contractAnomaly/progress', data);

export const submitNote = (data: { id: number; leaderNote: string }) =>
  request.put('/crm/contractAnomaly/note', data);

export const concludeAnomaly = (id: number) =>
  request.put(`/crm/contractAnomaly/conclude/${id}`);

export const dispatchAnomaly = (id: number, leaderNote: string) =>
  request.put(`/crm/contractAnomaly/dispatch/${id}`, { leaderNote });

export const exportContractAnomalies = (params: AnomalyQuery) =>
  request.get('/crm/contractAnomaly/export', { params, responseType: 'blob' });

export const generateAnomalies = () =>
  request.get('/crm/contractAnomaly/generate');
