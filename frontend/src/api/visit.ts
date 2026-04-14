import request from '../utils/request';

export interface VisitQuery {
  customerName?: string;
  visitDateStart?: string;
  visitDateEnd?: string;
  responsible?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listVisits = (params: VisitQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/visit/list', { params });

export const getVisit = (id: number) =>
  request.get<any, { data: any }>(`/crm/visit/${id}`);

export const updateVisit = (data: any) =>
  request.put('/crm/visit', data);

export const exportVisits = (params: VisitQuery) =>
  request.get('/crm/visit/export', { params, responseType: 'blob' });
