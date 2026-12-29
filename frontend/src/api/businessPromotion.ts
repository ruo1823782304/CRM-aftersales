import type { SortQuery } from '../hooks/useRecordSort';
import request from '../utils/request';

export interface BusinessPromotionQuery extends SortQuery {
  'params[dataScope]'?: string;
  publicationName?: string;
  serviceManager?: string;
  customerName?: string;
  productName?: string;
  followStatus?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listBusinessPromotions = (params: BusinessPromotionQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/businessPromotion/list', { params });
export const addBusinessPromotion = (data: any) => request.post('/crm/businessPromotion', data);
export const updateBusinessPromotion = (data: any) => request.put('/crm/businessPromotion', data);
export const deleteBusinessPromotions = (ids: number[]) => request.delete(`/crm/businessPromotion/${ids.join(',')}`);
export const exportBusinessPromotions = (params: BusinessPromotionQuery, ids?: number[]) =>
  request.get('/crm/businessPromotion/export', {
    params: ids?.length ? { ids: ids.join(',') } : params,
    responseType: 'blob',
  });
export const downloadBusinessPromotionTemplate = () =>
  request.get('/crm/businessPromotion/importTemplate', { responseType: 'blob' });
export const importBusinessPromotions = (data: FormData) =>
  request.post<any, any>('/crm/businessPromotion/importData', data, {
    headers: { 'Content-Type': 'multipart/form-data' }, timeout: 300000,
  });
