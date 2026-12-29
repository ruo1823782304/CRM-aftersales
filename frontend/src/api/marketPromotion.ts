import type { SortQuery } from '../hooks/useRecordSort';
import request from '../utils/request';

export interface MarketPromotionQuery extends SortQuery {
  promotionProduct?: string;
  institutionName?: string;
  institutionNature?: string;
  serviceManager?: string;
  contactPerson?: string;
  customerIntention?: string;
  pageNum?: number;
  pageSize?: number;
}

export const listMarketPromotions = (params: MarketPromotionQuery) =>
  request.get<any, { rows: any[]; total: number }>('/crm/marketPromotion/list', { params });
export const addMarketPromotion = (data: any) => request.post('/crm/marketPromotion', data);
export const updateMarketPromotion = (data: any) => request.put('/crm/marketPromotion', data);
export const deleteMarketPromotions = (ids: number[]) => request.delete(`/crm/marketPromotion/${ids.join(',')}`);
export const exportMarketPromotions = (params: MarketPromotionQuery, ids?: number[]) =>
  request.get('/crm/marketPromotion/export', { params: { ...params, ids: ids?.length ? ids.join(',') : undefined }, responseType: 'blob' });
export const downloadMarketPromotionTemplate = () =>
  request.get('/crm/marketPromotion/importTemplate', { responseType: 'blob' });
export const importMarketPromotions = (data: FormData) =>
  request.post<any, any>('/crm/marketPromotion/importData', data, {
    headers: { 'Content-Type': 'multipart/form-data' }, timeout: 300000,
  });
