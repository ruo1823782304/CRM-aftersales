import request from '../utils/request';

export interface InspectionQuery {
  customerName?: string;
  visitDateStart?: string;
  visitDateEnd?: string;
  responsible?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listInspections = (params: InspectionQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/inspection/list', { params });

export const getInspection = (id: number) =>
  request.get<any, { data: any }>(`/crm/inspection/${id}`);

export const updateInspection = (data: any) =>
  request.put('/crm/inspection', data);

export const exportInspections = (params: InspectionQuery) =>
  request.get('/crm/inspection/export', { params, responseType: 'blob' });
