import request from '../utils/request';

export interface PatchAnomalyQuery {
  customerName?: string;
  productModule?: string;
  anomalyCategory?: string;
  serviceManager?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listPatchAnomalies = (params: PatchAnomalyQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/patchAnomaly/list', { params });

export const getPatchAnomaly = (id: number) =>
  request.get<any, { data: any }>(`/crm/patchAnomaly/${id}`);

export const submitProgress = (data: {
  id: number;
  anomalyCategory: string;
  anomalyDetail: string;
  progress: string;
}) => request.put('/crm/patchAnomaly/progress', data);

export const submitNote = (data: { id: number; leaderNote: string }) =>
  request.put('/crm/patchAnomaly/note', data);

export const concludeAnomaly = (id: number) =>
  request.put(`/crm/patchAnomaly/conclude/${id}`);

export const dispatchPatchAnomaly = (id: number, leaderNote: string) =>
  request.put(`/crm/patchAnomaly/dispatch/${id}`, { leaderNote });

export const exportPatchAnomalies = (params: PatchAnomalyQuery) =>
  request.get('/crm/patchAnomaly/export', { params, responseType: 'blob' });

export const generatePatchAnomalies = () =>
  request.get('/crm/patchAnomaly/generate');
