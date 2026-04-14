import request from '../utils/request';

export interface OtherServiceQuery {
  customerName?: string;
  serviceType?: string;
  responsible?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listOtherServices = (params: OtherServiceQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/otherservice/list', { params });

export const getOtherService = (id: number) =>
  request.get<any, { data: any }>(`/crm/otherservice/${id}`);

export const updateOtherService = (data: any) =>
  request.put('/crm/otherservice', data);

export const exportOtherServices = (params: OtherServiceQuery) =>
  request.get('/crm/otherservice/export', { params, responseType: 'blob' });
